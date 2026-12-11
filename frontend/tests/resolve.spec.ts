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
  await expect(page.getByRole("heading", { name: "Demo sign-in" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Try the demo without signing in" })).toBeVisible();
  await page.getByLabel("Password").fill("incorrect-synthetic-password");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("alert")).toHaveText("Sign-in failed. Check the demo credentials and try again.");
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
  await page.getByRole("combobox", { name: "Status" }).selectOption("WAITING_FOR_MERCHANT");
  await page.getByLabel("Follow-up date").fill("2026-12-12");
  await page.getByRole("button", { name: "Save changes" }).click();
  await expect(page.getByRole("status").filter({ hasText: "Case updated." })).toHaveText("Case updated.");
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

test("reviews synthetic evidence and downloads the approved case export", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await page.goto("/oauth2/authorization/resolve");
  await page.getByLabel("Username").fill("synthetic-shopper");
  await page.getByLabel("Password").fill("synthetic-local-only");
  await page.getByRole("button", { name: "Sign in" }).click();
  await page.getByLabel("Case title").fill("Synthetic evidence workflow");
  await page.getByLabel("Merchant").fill("Example Shop");
  await page.getByRole("button", { name: "Create case" }).click();
  await page.getByRole("link", { name: "Synthetic evidence workflow" }).click();
  await page.getByRole("button", { name: "Add evidence" }).click();
  await expect(page.getByRole("main").getByRole("alert")).toHaveText("Choose one evidence source: upload a text file or paste text.");
  await page.getByLabel("Or paste evidence").fill("Purchase amount: INR 123.40\nRefund issued: Checking");
  await page.getByRole("button", { name: "Add evidence" }).focus();
  await page.keyboard.press("Enter");
  const candidate = page.getByRole("listitem").filter({ has: page.getByText("Purchase or charged amount · INR 123.40") });
  await expect(candidate.getByText("Purchase amount: INR 123.40", { exact: false })).toBeVisible();
  await candidate.getByRole("button", { name: "Confirm", exact: true }).click();
  await expect(page.getByRole("listitem").filter({ hasText: "Exact order unknown" })).toContainText("INR 123.40");
  const claim = page.getByRole("listitem").filter({ has: page.getByText("Merchant claimed refund issuance · Checking") });
  await claim.getByRole("button", { name: "Correct" }).click();
  await expect(page.getByLabel("Fact type")).toBeFocused();
  await page.getByLabel("Details", { exact: true }).fill("Merchant says the refund is under review");
  await page.getByRole("button", { name: "Save fact" }).click();
  await expect(claim).toContainText("rejected");
  await expect(claim.getByRole("link", { name: "Download source" })).toBeVisible();
  await expect(page.getByText("Merchant claimed refund issuance · Merchant says the refund is under review", { exact: true }).first()).toBeVisible();
  await page.getByLabel("Complaint draft").fill("Synthetic approved complaint");
  await page.getByRole("checkbox", { name: "pasted-evidence.txt" }).check();
  await page.getByRole("button", { name: "Preview export" }).click();
  await expect(page.getByRole("heading", { name: "Export preview" })).toBeVisible();
  await expect(page.getByText(/all confirmed facts in the chronology/)).toBeVisible();
  const archive = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download grievance ZIP" }).click();
  expect((await archive).suggestedFilename()).toBe("resolve-grievance.zip");
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
});

test("runs the isolated demo without a consumer session and rejects unknown selections", async ({ page, request }) => {
  await page.goto("/demo/");
  await expect(page.getByRole("heading", { name: "Synthetic demonstration" })).toBeVisible();
  await page.getByRole("checkbox", { name: "Purchase or charged amount · INR 499.90" }).check();
  await page.getByRole("button", { name: "Preview sample package" }).click();
  await expect(page.getByText(/SYNTHETIC DEMONSTRATION — DO NOT SUBMIT/)).toContainText("INR 499.90");
  const archive = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download sample ZIP" }).click();
  expect((await archive).suggestedFilename()).toBe("resolve-synthetic-demo.zip");
  await page.getByRole("button", { name: "Reset demo" }).click();
  await expect(page.getByRole("heading", { name: "Sample preview" })).toHaveCount(0);
  const token = await request.get("/api/v1/demo");
  expect(token.headers()["x-csrf-token"]).toBeTruthy();
  const result = await request.post("/api/v1/demo/preview", {
    headers: { Origin: "http://localhost:18080", "X-CSRF-TOKEN": token.headers()["x-csrf-token"] },
    data: { acceptedFactIds: ["00000000-0000-4000-8000-000000000001"], selectedAttachmentIds: [] },
  });
  expect(result.status()).toBe(422);
});

test("deleting a Resolve account revokes both sessions and a later sign-in starts empty", async ({ browser, page, baseURL }) => {
  const second = await browser.newContext({ baseURL });
  try {
    async function signIn(login: typeof page) {
      await login.goto("/oauth2/authorization/resolve");
      await login.getByLabel("Username").fill("synthetic-shopper");
      await login.getByLabel("Password").fill("synthetic-local-only");
      await login.getByRole("button", { name: "Sign in" }).click();
      await expect(login.getByRole("heading", { name: "Your cases" })).toBeVisible();
    }
    await signIn(page);
    const other = await second.newPage();
    await signIn(other);
    const prior = await (await page.request.get("/api/v1/session")).json();
    await page.getByLabel("Case title").fill("Deletion verification case");
    await page.getByLabel("Merchant").fill("Fictional merchant");
    await page.getByRole("button", { name: "Create case" }).click();
    const path = await page.getByRole("link", { name: "Deletion verification case" }).getAttribute("href");
    const caseId = new URL(path!, "http://localhost").searchParams.get("id");
    const privatePath = `/api/v1/cases/${caseId}`;
    const withoutCsrf = await page.request.delete("/api/v1/account", {
      headers: { Origin: "http://localhost:18080" }, data: { confirm: true },
    });
    expect(withoutCsrf.status()).toBe(403);
    const declined = await page.request.delete("/api/v1/account", {
      headers: { Origin: "http://localhost:18080", "X-CSRF-TOKEN": prior.csrfToken }, data: { confirm: false },
    });
    expect(declined.status()).toBe(422);
    page.once("dialog", dialog => dialog.accept());
    await page.getByRole("button", { name: "Delete Resolve account" }).click();
    await expect(page.getByRole("heading", { name: "Resolve a merchant grievance" })).toBeVisible();
    expect((await page.request.get(privatePath)).status()).toBe(401);
    expect((await other.request.get("/api/v1/session")).status()).toBe(401);
    await page.goto("/oauth2/authorization/resolve");
    await expect(page.getByRole("heading", { name: "Your cases" })).toBeVisible();
    const fresh = await (await page.request.get("/api/v1/session")).json();
    expect(fresh.accountId).not.toBe(prior.accountId);
    await expect(page.getByText("You haven’t created a case yet.")).toBeVisible();
    expect((await page.request.get(privatePath)).status()).toBe(404);
  } finally {
    await second.close();
  }
});
