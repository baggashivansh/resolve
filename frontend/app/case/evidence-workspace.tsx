"use client";

import { useState, type FormEvent } from "react";
import { message, request, RequestError, type Case, type Session } from "../api";

type Attachment = { id: string; name: string; sizeBytes: number; extractionWarning: string | null };
export type Fact = {
  id: string; kind: string; state: "PENDING" | "CONFIRMED" | "REJECTED";
  value: { text: string | null; amount: string | null; date: string | null; precision: string | null };
  source: { attachmentId: string; start: number; end: number; excerpt: string } | null;
};
export type Detail = Case & {
  attachments: Attachment[]; facts: Fact[];
  timeline: { factId: string; date: string | null; precision: string | null; orderUncertain: boolean }[];
  gaps: { code: string; label: string; relatedFactIds: string[] }[];
  draft: { text: string; caseVersion: number };
  guidance: { route: string | null; sourceUrl: string | null; reviewedOn: string; reason: string };
};
export type Preview = { draftText: string; items: Attachment[]; previewToken: string; totalInputBytes: number };

const kinds = {
  ORDER_REFERENCE: "Order or invoice reference", REFUND_REFERENCE: "Refund reference", PURCHASE: "Purchase date",
  CANCELLATION: "Cancellation date", RETURN: "Return date", REFUND_PROMISE: "Refund promise",
  MERCHANT_RESPONSE: "Merchant response", REFUND_ISSUED: "Merchant claimed refund issuance",
  PAYMENT: "Purchase or charged amount", DISPUTED_AMOUNT: "Disputed amount", REFUND_AMOUNT: "Refund amount",
  EXPECTED_CHARGE: "Expected charge", PAYMENT_CREDIT: "Payment credit received",
  SUPPORTING_RECORD: "Supporting receipt or statement", NOTE: "Note",
};

export function factText(fact: Fact) {
  const { text, amount, date, precision } = fact.value;
  return [kinds[fact.kind as keyof typeof kinds] ?? fact.kind, text, amount && `INR ${amount}`,
    date && date.slice(0, precision === "YEAR" ? 4 : precision === "MONTH" ? 7 : 10)].filter(Boolean).join(" · ");
}

export async function download(path: string, body: unknown, headers: Record<string, string>, name: string) {
  const response = await fetch(path, {
    method: "POST", cache: "no-store", headers: { ...headers, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!response.ok) throw new RequestError(response.status);
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export default function EvidenceWorkspace({ data, session, version, refresh, parentBusy }: {
  data: Detail; session: Session; version: string; refresh: () => Promise<void>; parentBusy: boolean;
}) {
  const base = `/api/v1/cases/${data.id}`;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [correction, setCorrection] = useState<Fact>();
  const [edited, setEdited] = useState<string>();
  const [selected, setSelected] = useState<string[]>([]);
  const [preview, setPreview] = useState<{ result: Preview; body: { attachmentIds: string[]; draftText?: string };
    version: string }>();
  const blocked = busy || parentBusy;
  const writable = data.status !== "CLOSED";
  const headers = { "X-CSRF-TOKEN": session.csrfToken, "If-Match": version };

  async function action(work: () => Promise<void>) {
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await work();
    } catch (cause) {
      setError(message(cause));
      if (cause instanceof RequestError && cause.status === 412) {
        try { await refresh(); } catch (refreshError) { setError(message(refreshError)); }
      }
    } finally { setBusy(false); }
  }

  async function write(path: string, method: string, body?: unknown, match = version) {
    return request<unknown>(base + path, {
      method, headers: { ...headers, "If-Match": match,
        ...(body === undefined || body instanceof FormData ? {} : { "Content-Type": "application/json" }) },
      body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body),
    });
  }

  function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const fields = new FormData(form);
    const file = fields.get("upload");
    const text = String(fields.get("evidence") ?? "");
    if ((file instanceof File && file.size > 0) === Boolean(text.trim())) {
      setError("Choose one evidence source: upload a text file or paste text.");
      return;
    }
    const evidence = file instanceof File && file.size > 0 ? file : new File([text], "pasted-evidence.txt", { type: "text/plain" });
    if (evidence.size > 256 * 1024) { setError("Evidence must be 256 KiB or smaller."); return; }
    const payload = new FormData();
    payload.set("file", evidence);
    void action(async () => {
      await write("/attachments", "POST", payload);
      await refresh();
      form.reset();
      setNotice("Evidence added. Review the suggested facts before using them.");
    });
  }

  function saveFact(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const fields = new FormData(form);
    const value = (name: string) => String(fields.get(name) ?? "").trim();
    const date = value("date");
    const amount = value("amount");
    const body = {
      kind: value("kind"), value: {
        text: value("text") || null, amount: amount || null,
        date: date ? date.padEnd(4).concat(date.length === 4 ? "-01-01" : date.length === 7 ? "-01" : "") : null,
        precision: !date ? null : date.length === 4 ? "YEAR" : date.length === 7 ? "MONTH" : "DAY",
      },
    };
    void action(async () => {
      let match = version;
      if (correction?.state === "PENDING") {
        const rejected = await write(`/facts/${correction.id}`, "PATCH", { state: "REJECTED" });
        match = rejected.version ?? version;
        setCorrection({ ...correction, state: "REJECTED" });
        await refresh();
      }
      await write("/facts", "POST", body, match);
      await refresh();
      form.reset();
      setCorrection(undefined);
      setNotice("Fact saved.");
    });
  }

  const validPreview = preview && preview.version === version;
  return <>
    <section className="panel" aria-labelledby="evidence-heading">
      <h2 id="evidence-heading">Evidence</h2>
      {error && <p role="alert">{error}</p>}
      <p role="status" aria-label="Evidence activity">{notice}</p>
      {writable && <form onSubmit={upload}>
        <p>Upload one UTF-8 text file or paste text. Each attachment can be up to 256 KiB.</p>
        <label>UTF-8 text file<input type="file" name="upload" accept=".txt,text/plain" /></label>
        <label>Or paste evidence<textarea name="evidence" rows={4} /></label>
        <button type="submit" disabled={blocked}>Add evidence</button>
      </form>}
      {data.attachments.length === 0 ? <p>No evidence added.</p> : <ul>{data.attachments.map(item => <li key={item.id}>
        <a href={`${base}/attachments/${item.id}`}>{item.name}</a> ({item.sizeBytes} bytes)
        {item.extractionWarning && <p>{item.extractionWarning}</p>}
        {writable && <button type="button" disabled={blocked} onClick={() => {
          if (!window.confirm("Delete this attachment and its source-linked facts?")) return;
          void action(async () => {
            await write(`/attachments/${item.id}`, "DELETE");
            await refresh();
            setSelected(items => items.filter(id => id !== item.id));
            setNotice("Attachment deleted.");
          });
        }}>Delete attachment</button>}
      </li>)}</ul>}
    </section>
    <section className="panel" aria-labelledby="facts-heading">
      <h2 id="facts-heading">Review facts</h2>
      {data.facts.length === 0 && <p>Suggested facts appear after you add supported evidence.</p>}
      <ul>{data.facts.map(fact => <li key={fact.id}>
        <strong>{factText(fact)}</strong> · {fact.state.toLowerCase()}
        {fact.source && <blockquote>{fact.source.excerpt} <a href={`${base}/attachments/${fact.source.attachmentId}`}>Download source</a></blockquote>}
        {writable && fact.state === "PENDING" && <div>
          {(["CONFIRMED", "REJECTED"] as const).map(state => <button key={state} type="button" disabled={blocked}
            onClick={() => void action(async () => {
              await write(`/facts/${fact.id}`, "PATCH", { state });
              await refresh();
              setNotice(state === "CONFIRMED" ? "Fact confirmed." : "Candidate rejected.");
            })}>{state === "CONFIRMED" ? "Confirm" : "Reject"}</button>)}
          <button type="button" disabled={blocked} onClick={() => {
            setCorrection(fact);
            window.requestAnimationFrame(() => document.getElementById("fact-kind")?.focus());
          }}>Correct</button>
        </div>}
        {writable && fact.state === "CONFIRMED" && <button type="button" disabled={blocked} onClick={() => {
          if (window.confirm("Remove this confirmed fact?")) void action(async () => {
            await write(`/facts/${fact.id}`, "DELETE");
            await refresh();
            setNotice("Fact removed.");
          });
        }}>Remove fact</button>}
      </li>)}</ul>
      {writable && <form key={correction?.id} onSubmit={saveFact}>
        <h3>{correction ? "Save a corrected fact" : "Add a confirmed fact"}</h3>
        {correction && <p>The original candidate is kept with its source and marked rejected.</p>}
        <label>Fact type<select id="fact-kind" name="kind" defaultValue={correction?.kind ?? "ORDER_REFERENCE"}>
          {Object.entries(kinds).map(([kind, label]) => <option key={kind} value={kind}>{label}</option>)}
        </select></label>
        <label>Details<input name="text" maxLength={1000} defaultValue={correction?.value.text ?? ""} /></label>
        <label>Amount in INR<input name="amount" inputMode="decimal" pattern="[0-9]{1,10}[.][0-9]{2}" placeholder="499.90" defaultValue={correction?.value.amount ?? ""} /></label>
        <label>Date (YYYY, YYYY-MM or YYYY-MM-DD)<input name="date" pattern="[0-9]{4}(-[0-9]{2}(-[0-9]{2})?)?"
          defaultValue={correction?.value.date?.slice(0, correction.value.precision === "YEAR" ? 4 : correction.value.precision === "MONTH" ? 7 : 10)} /></label>
        <button type="submit" disabled={blocked}>Save fact</button>
        {correction && <button type="button" disabled={blocked} onClick={() => setCorrection(undefined)}>Cancel correction</button>}
      </form>}
    </section>
    <section className="panel">
      <h2>Confirmed timeline</h2>
      {data.timeline.length === 0 ? <p>Confirm a fact to start your timeline.</p> : <ol>{data.timeline.map(entry => {
        const fact = data.facts.find(item => item.id === entry.factId);
        return fact && <li key={entry.factId}>{factText(fact)}
          {entry.orderUncertain && " · Exact order unknown"}
          {fact.source && <> · <a href={`${base}/attachments/${fact.source.attachmentId}`}>Source</a></>}
        </li>;
      })}</ol>}
      <h3>Evidence to check</h3>
      <p>Suggestions for preparing your case.</p>
      {data.gaps.length === 0 ? <p>No outstanding suggestions.</p> : <ul>{data.gaps.map(gap =>
        <li key={gap.code}>{gap.label}</li>)}</ul>}
    </section>
    <section className="panel">
      <h2>Complaint and export</h2>
      <p>{data.guidance.reason}</p>
      {data.guidance.sourceUrl && <p><a href={data.guidance.sourceUrl}>{data.guidance.route}</a> · Reviewed {data.guidance.reviewedOn}</p>}
      <label>Complaint draft<textarea rows={10} value={edited ?? data.draft.text} onChange={event => {
        setEdited(event.target.value); setPreview(undefined);
      }} /></label>
      {edited !== undefined && <button type="button" onClick={() => { setEdited(undefined); setPreview(undefined); }}>Restore generated draft</button>}
      <fieldset>
        <legend>Evidence to include</legend>
        {data.attachments.map(item => <label key={item.id}><input type="checkbox" checked={selected.includes(item.id)}
          onChange={event => {
            setSelected(event.target.checked ? [...selected, item.id] : selected.filter(value => value !== item.id));
            setPreview(undefined);
          }} /> {item.name}</label>)}
      </fieldset>
      <button type="button" disabled={blocked} onClick={() => void action(async () => {
        setPreview(undefined);
        const body = { attachmentIds: selected, draftText: edited };
        const result = await request<Preview>(base + "/export-preview", {
          method: "POST", headers: { ...headers, "Content-Type": "application/json" }, body: JSON.stringify(body),
        });
        setPreview({ result: result.data, body, version });
      })}>Preview export</button>
      {validPreview && <div>
        <h3>Export preview</h3>
        <p>The ZIP includes your complaint, all confirmed facts in the chronology and the selected attachments. Review it for sensitive information before sharing.</p>
        <p>{preview.result.items.map(item => item.name).join(", ") || "No attachments selected"}</p>
        <pre>{preview.result.draftText}</pre>
        <button type="button" disabled={blocked} onClick={() => void action(async () => {
          await download(base + "/export", { ...preview.body, previewToken: preview.result.previewToken }, headers, "resolve-grievance.zip");
          setNotice("Grievance package downloaded.");
        })}>Download grievance ZIP</button>
      </div>}
    </section>
  </>;
}
