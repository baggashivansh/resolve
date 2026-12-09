import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import type { NextConfig } from "next";

const stages = [
  ["01-understand", "Understand"], ["02-plan", "Plan"], ["03-build", "Build"],
  ["04-test", "Test"], ["05-review", "Review"], ["06-document", "Document"],
  ["07-ship", "Ship"], ["08-automate", "Automate"],
] as const;

const artifactOrigin = "https://github.com";

const labels: Record<string, string> = {
  PRIMARY_VALIDATION_PENDING: "Primary validation pending",
  AWAITING_APPROVAL: "Awaiting approval",
  APPROVED: "Approved",
  IN_PROGRESS: "In progress",
  VERIFICATION_PENDING: "Verification pending",
  COMPLETE: "Complete",
  NOT_STARTED: "Not started",
};

export function projectEvidence(manifest: {
  publicationStatus?: string;
  stages: { id: string; status: string }[];
  publicArtifactAllowlist: { stageId: string; title: string; url: string }[];
}) {
  const allowlist = manifest.publicationStatus === "APPROVED" ? manifest.publicArtifactAllowlist : [];
  return stages.map(([id, title]) => ({
    id, title,
    status: labels[manifest.stages.find(stage => stage.id === id)?.status ?? ""] ?? "Status unverified",
    artifacts: allowlist.filter(artifact => artifact.stageId === id).map(artifact => {
      const url = new URL(artifact.url);
      if (url.origin !== artifactOrigin || url.username || url.password || url.search || url.hash
          || url.href !== artifact.url || !/^\/[\w.-]+\/[\w.-]+\/(?:blob|releases\/download)\/[\w./-]+$/.test(url.pathname)
          || url.pathname.includes("//") || !artifact.title.trim() || artifact.title.length > 120) {
        throw new Error("Invalid public evidence artifact");
      }
      return { title: artifact.title, url: url.href };
    }),
  }));
}

export default function config(): NextConfig {
  const manifest = JSON.parse(readFileSync(resolve(process.cwd(), "../evidence/manifest.json"), "utf8"));
  return {
    output: "export",
    trailingSlash: true,
    poweredByHeader: false,
    env: { RESOLVE_PUBLIC_EVIDENCE: JSON.stringify(projectEvidence(manifest)) },
  };
}
