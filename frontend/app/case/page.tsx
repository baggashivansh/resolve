"use client";

import { type FormEvent, Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { message, request, RequestError, statuses, type Session } from "../api";

import EvidenceWorkspace, { type Detail } from "./evidence-workspace";

function Workspace() {
  const id = useSearchParams().get("id") ?? "";
  const valid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id);
  const [view, setView] = useState<{ data: Detail; version: string | null }>();
  const [session, setSession] = useState<Session>();
  const [error, setError] = useState("");
  const [anonymous, setAnonymous] = useState(false);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState("");

  useEffect(() => {
    if (!valid) return;
    const controller = new AbortController();
    const options = { signal: controller.signal };
    Promise.all([request<Session>("/api/v1/session", options), request<Detail>(`/api/v1/cases/${id}`, options)])
      .then(([current, found]) => {
        if (controller.signal.aborted) return;
        setSession(current.data);
        setView(found);
      }).catch(cause => {
        if (controller.signal.aborted) return;
        if (cause instanceof RequestError && cause.status === 401) setAnonymous(true);
        setError(message(cause));
      });
    return () => controller.abort();
  }, [id, valid]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || !view?.version || busy) return;
    const fields = Object.fromEntries(new FormData(event.currentTarget));
    const patch = view.data.status === "CLOSED" ? { status: "OPEN" } :
      { ...fields, followUpOn: fields.followUpOn || null };
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const saved = await request<Detail>(`/api/v1/cases/${id}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": session.csrfToken, "If-Match": view.version },
        body: JSON.stringify(patch),
      });
      setView(saved);
      setNotice("Case updated.");
    } catch (cause) {
      setError(message(cause));
    } finally {
      setBusy(false);
    }
  }

  async function deleteCase() {
    if (!session || !view?.version || busy || !window.confirm("Delete this case and all its evidence and facts?")) return;
    setBusy(true);
    setError("");
    try {
      await request(`/api/v1/cases/${id}`, {
        method: "DELETE",
        headers: { "X-CSRF-TOKEN": session.csrfToken, "If-Match": view.version },
      });
      window.location.assign("/cases/");
    } catch (cause) {
      setError(message(cause));
      setBusy(false);
    }
  }

  return (
    <>
      <a href="/cases/">Back to cases</a>
      <h1>{view?.data.title ?? "Case workspace"}</h1>
      {!valid ? <p role="alert">This case link is invalid.</p> : error && <p role="alert">{error}</p>}
      {anonymous && <a className="button" href="/oauth2/authorization/resolve">Sign in</a>}
      <p role="status">{notice || (valid && !view && !error ? "Loading case…" : "")}</p>
      {view && (
        <section className="panel" aria-labelledby="case-details">
          <h2 id="case-details">Case details</h2>
          <p>{view.data.merchant} · {statuses[view.data.status]}</p>
          <form key={view.version} onSubmit={save}>
            {view.data.status === "CLOSED" ? <button type="submit" disabled={busy}>Reopen case</button> : (
              <>
                <label>Case title<input name="title" required maxLength={120} defaultValue={view.data.title} /></label>
                <label>Merchant<input name="merchant" required maxLength={120} defaultValue={view.data.merchant} /></label>
                <label>Status<select name="status" defaultValue={view.data.status}>
                  {Object.entries(statuses).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select></label>
                <label>Follow-up date<input type="date" name="followUpOn" defaultValue={view.data.followUpOn ?? ""} /></label>
                <button type="submit" disabled={busy}>Save changes</button>
              </>
            )}
          </form>
          <div className="actions"><button type="button" className="secondary" disabled={busy} onClick={deleteCase}>Delete case</button></div>
        </section>
      )}
      {view?.version && session && <EvidenceWorkspace key={id} data={view.data} session={session}
        version={view.version} parentBusy={busy}
        refresh={async () => setView(await request<Detail>(`/api/v1/cases/${id}`))} />}
    </>
  );
}

export default function CasePage() {
  return <Suspense fallback={<p role="status">Loading case…</p>}><Workspace /></Suspense>;
}
