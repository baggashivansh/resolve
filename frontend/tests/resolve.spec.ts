import { expect, test } from "@playwright/test";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { projectEvidence } from "../next.config";

test("creates and updates an owned case through a loopback OIDC session", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await page.goto("/");
  await page.keyboard.press("Tab");
  await expect(page.getByRole("link", { name: "Skip to main content" })).toBeFocused();
  await page.goto("/login/oauth2/code/resolve?error=access_denied&error_description=PRIVATE_PROVIDER_DETAIL");
  await expect(page.getByRole("main").getByRole("alert")).toHaveText("Sign-in could not be completed. Please try again.");
  await expect(page.getByText("PRIVATE_PROVIDER_DETAIL")).toHaveCount(0);
  await page.getByRole("link", { name: "Sign in", exact: true }).click();
  await page.getByLabel("Username").fill("synthetic-shopper");
  await page.getByLabel("Password").fill("synthetic-local-only");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("heading", { name: "Create a case" })).toBeVisible();
  const title = `Refund check ${Date.now()}`;
  await page.getByLabel("Case title").fill(title);
  await page.getByLabel("Merchant").fill("Fictional Store");
  let refreshAttempts = 0;
  await page.route("**/api/v1/cases", async route => {
    if (route.request().method() !== "GET") {
      await route.continue();
      return;
    }
    refreshAttempts++;
    await route.fulfill({ status: 503, json: { title: "List unavailable" } });
  });
  await page.getByRole("button", { name: "Create case" }).click();
  const link = page.getByRole("link", { name: title });
  await expect(link).toBeVisible();
  await expect(page.getByRole("status")).toHaveText("Case created.");
  await expect(page.getByRole("main").getByRole("alert")).toHaveCount(0);
  expect(refreshAttempts).toBe(0);
  await page.unroute("**/api/v1/cases");
  const deepLink = await link.getAttribute("href");
  expect(deepLink).toMatch(/^\/case\/\?id=[0-9a-f-]{36}$/);
  await page.goto(deepLink!);
  await page.reload();
  await expect(page.getByRole("heading", { name: title })).toBeVisible();
  await page.getByLabel("Status").selectOption("WAITING_FOR_MERCHANT");
  await page.getByLabel("Follow-up date").fill("2026-12-12");
  await page.getByRole("button", { name: "Save changes" }).click();
  await expect(page.getByRole("status")).toHaveText("Case updated.");
  await page.reload();
  await expect(page.getByLabel("Follow-up date")).toHaveValue("2026-12-12");
  await page.goto("/case/?id=invalid");
  await expect(page.getByRole("main").getByRole("alert")).toHaveText("This case link is invalid.");
  await page.goto("/case/?id=00000000-0000-4000-8000-000000000002");
  await expect(page.getByRole("main").getByRole("alert")).toHaveText("This case is unavailable.");
  const privatePath = await page.request.get("/evidence/02-plan/record.md");
  expect(privatePath.status()).toBe(403);
  await page.getByRole("link", { name: "Back to cases" }).click();
  await page.getByRole("button", { name: "Sign out" }).click();
  await expect(page.getByRole("heading", { name: "Resolve a merchant grievance" })).toBeVisible();
  await page.goto(deepLink!);
  await expect(page.getByRole("main").getByRole("alert")).toContainText("Sign in to continue");
});

test("projects allowlisted synthetic evidence and exports no private records", async ({ page, request }) => {
  const fixture = {
    publicationStatus: "APPROVED",
    stages: [{ id: "01-understand", status: "PRIMARY_VALIDATION_PENDING" }],
    records: [{ id: "fixture-private", path: "evidence/fixture-private.md", prompt: "PRIVATE_SYNTHETIC_MARKER" }],
    publicArtifactAllowlist: [{ stageId: "01-understand", title: "Approved synthetic report",
      url: "https://github.com/example/project/blob/main/public-report.md" }],
  };
  const projection = projectEvidence(fixture);
  expect(projection[0].artifacts).toEqual([{ title: "Approved synthetic report",
    url: "https://github.com/example/project/blob/main/public-report.md" }]);
  expect(JSON.stringify(projection)).not.toMatch(/fixture-private|PRIVATE_SYNTHETIC_MARKER/);
  for (const publicationStatus of [undefined, "UNAPPROVED", "INVALID"]) {
    const privateProjection = projectEvidence({ ...fixture, publicationStatus });
    expect(privateProjection.flatMap(stage => stage.artifacts)).toEqual([]);
    expect(JSON.stringify(privateProjection)).not.toContain("Approved synthetic report");
  }
  for (const url of [
    "file:///private/fixture", "https://example.org/public-report",
    "https://localhost/project/repo/blob/main/file", "https://192.168.1.1/project/repo/blob/main/file",
    "https://private@github.com/project/repo/blob/main/file",
    "https://github.com/project/repo/blob/main/file#private",
    "https://github.com/project/repo/blob/main/%2e%2e/private",
  ]) {
    expect(() => projectEvidence({ ...fixture, publicArtifactAllowlist: [
      { stageId: "01-understand", title: "Prohibited fixture", url },
    ] })).toThrow("Invalid public evidence artifact");
  }

  await page.goto("/evidence/");
  await expect(page.getByText("No evidence artifacts have been approved for publication.")).toBeVisible();
  await expect(page.getByRole("listitem")).toHaveCount(8);
  const privatePath = await request.get("/evidence/02-plan/record.md");
  expect(privatePath.status()).toBe(401);
  expect(await privatePath.text()).not.toContain("Stage 02");

  const privateMarkers = /RES-01-001|RES-02-002|fixture-private|PRIVATE_SYNTHETIC_MARKER|publicArtifactAllowlist/;
  for (const file of readdirSync("out", { recursive: true, encoding: "utf8" })) {
    if (/\.(js|json|txt|html)$/.test(file)) {
      expect(readFileSync(join("out", file), "utf8"), file).not.toMatch(privateMarkers);
    }
  }
});
