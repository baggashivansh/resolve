import type { projectEvidence } from "../../next.config";

export const metadata = { title: "Engineering evidence" };

export default function Evidence() {
  const stages: ReturnType<typeof projectEvidence> = JSON.parse(process.env.RESOLVE_PUBLIC_EVIDENCE ?? "[]");
  return (
    <>
      <h1>Engineering evidence</h1>
      {stages.every(stage => stage.artifacts.length === 0) && <p>No evidence artifacts have been approved for publication.</p>}
      <section className="panel" aria-labelledby="lifecycle">
        <h2 id="lifecycle">Lifecycle status</h2>
        <ol>{stages.map(stage => (
          <li key={stage.id}>
            <strong>{stage.title}</strong> · {stage.status}
            {stage.artifacts.length > 0 && <ul>{stage.artifacts.map(artifact =>
              <li key={artifact.url}><a href={artifact.url} rel="noreferrer">{artifact.title}</a></li>
            )}</ul>}
          </li>
        ))}</ol>
      </section>
    </>
  );
}
