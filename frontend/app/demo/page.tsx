"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { message, request } from "../api";
import { download, factText, type Fact, type Preview } from "../case/evidence-workspace";

type Demo = { title: string; merchant: string; evidence: string; attachmentId: string; facts: Fact[] };
type Selection = { acceptedFactIds: string[]; selectedAttachmentIds: string[] };

export default function DemoPage() {
  const [demo, setDemo] = useState<Demo & { csrf: string }>();
  const [selected, setSelected] = useState<string[]>([]);
  const [attachment, setAttachment] = useState(false);
  const [preview, setPreview] = useState<{ data: Preview; selection: Selection }>();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    request<Demo>("/api/v1/demo", { signal: controller.signal }).then(result => {
      if (!result.csrf) throw new Error("Demo request token unavailable");
      setDemo({ ...result.data, csrf: result.csrf });
    })
      .catch(cause => { if (!controller.signal.aborted) setError(message(cause)); });
    return () => controller.abort();
  }, []);

  async function action(work: () => Promise<void>) {
    setBusy(true);
    setError("");
    try { await work(); } catch (cause) { setError(message(cause)); } finally { setBusy(false); }
  }

  return <>
    <Link href="/">Back to home</Link>
    <h1>Synthetic demonstration</h1>
    <p>This fictional case uses sample evidence. The package is labeled for demonstration only.</p>
    {error && <p role="alert">{error}</p>}
    {!demo && !error && <p role="status">Loading demo…</p>}
    {demo && <section className="panel">
      <h2>{demo.title}</h2>
      <p>{demo.merchant}</p>
      <pre>{demo.evidence}</pre>
      <fieldset disabled={busy}>
        <legend>Facts to confirm for this sample</legend>
        {demo.facts.map(fact => <label key={fact.id}><input type="checkbox" checked={selected.includes(fact.id)}
          onChange={event => { setSelected(event.target.checked ? [...selected, fact.id] : selected.filter(id => id !== fact.id)); setPreview(undefined); }} />
          {factText(fact)}</label>)}
      </fieldset>
      <label><input type="checkbox" checked={attachment} disabled={busy}
        onChange={event => { setAttachment(event.target.checked); setPreview(undefined); }} /> Include sample attachment</label>
      <button type="button" disabled={busy} onClick={() => void action(async () => {
        const selection = { acceptedFactIds: selected, selectedAttachmentIds: attachment ? [demo.attachmentId] : [] };
        const result = await request<Preview>("/api/v1/demo/preview", { method: "POST",
          headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": demo.csrf }, body: JSON.stringify(selection) });
        setPreview({ data: result.data, selection });
      })}>Preview sample package</button>
      <button type="button" disabled={busy} onClick={() => { setSelected([]); setAttachment(false); setPreview(undefined); setError(""); }}>Reset demo</button>
      {preview && <>
        <h3>Sample preview</h3>
        <pre>{preview.data.draftText}</pre>
        <button type="button" disabled={busy} onClick={() => void action(() =>
          download("/api/v1/demo/export", preview.selection, { "X-CSRF-TOKEN": demo.csrf }, "resolve-synthetic-demo.zip"))}>Download sample ZIP</button>
      </>}
    </section>}
  </>;
}
