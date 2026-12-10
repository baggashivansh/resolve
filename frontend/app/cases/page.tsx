"use client";

import { type FormEvent, useEffect, useRef, useState } from "react";
import { message, request, RequestError, statuses, type Case, type CaseList, type Session } from "../api";

export default function Cases() {
  const [session, setSession] = useState<Session>();
  const [list, setList] = useState<CaseList>();
  const [anonymous, setAnonymous] = useState(false);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState("");
  const pending = useRef<{ body: string; key: string } | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    Promise.all([
      request<Session>("/api/v1/session", { signal: controller.signal }),
      request<CaseList>("/api/v1/cases", { signal: controller.signal }),
    ]).then(([current, cases]) => {
      if (controller.signal.aborted) return;
      setSession(current.data);
      setList(cases.data);
    }).catch(cause => {
      if (controller.signal.aborted) return;
      if (cause instanceof RequestError && cause.status === 401) setAnonymous(true);
      else setError(message(cause));
    });
    return () => controller.abort();
  }, []);

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || busy) return;
    const form = event.currentTarget;
    const body = JSON.stringify(Object.fromEntries(new FormData(form)));
    if (pending.current?.body !== body) pending.current = { body, key: crypto.randomUUID() };
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const { data: created } = await request<Case>("/api/v1/cases", {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": session.csrfToken, "Idempotency-Key": pending.current.key },
        body,
      });
      pending.current = null;
      form.reset();
      setNotice("Case created.");
      setList(current => current && ({
        ...current, items: [created, ...current.items.filter(item => item.id !== created.id)],
      }));
    } catch (cause) {
      setError(message(cause));
    } finally {
      setBusy(false);
    }
  }

  async function more() {
    if (!list?.nextCursor || busy) return;
    setBusy(true);
    setError("");
    try {
      const { data } = await request<CaseList>(`/api/v1/cases?cursor=${encodeURIComponent(list.nextCursor)}`);
      const loadedIds = new Set(list.items.map(item => item.id));
      setList({ items: [...list.items, ...data.items.filter(item => !loadedIds.has(item.id))],
        nextCursor: data.nextCursor });
    } catch (cause) {
      setError(message(cause));
    } finally {
      setBusy(false);
    }
  }

  async function signOut() {
    if (!session || busy) return;
    setBusy(true);
    setError("");
    try {
      await request("/logout", { method: "POST", headers: { "X-CSRF-TOKEN": session.csrfToken } });
      location.assign("/");
    } catch (cause) {
      setError(message(cause));
      setBusy(false);
    }
  }

  async function deleteAccount() {
    if (!session || busy || !window.confirm("Delete your Resolve account and all its cases and evidence? Your sign-in provider account will remain active.")) return;
    setBusy(true);
    setError("");
    try {
      await request("/api/v1/account", {
        method: "DELETE",
        headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": session.csrfToken },
        body: JSON.stringify({ confirm: true }),
      });
      window.location.assign("/");
    } catch (cause) {
      setError(cause instanceof RequestError && cause.status === 409
        ? "Sign out and sign in again before deleting your Resolve account." : message(cause));
      setBusy(false);
    }
  }

  return (
    <>
      <h1>Your cases</h1>
      <p role="status">{notice || (!session && !anonymous && !error ? "Loading cases…" : "")}</p>
      {error && <p role="alert">{error}</p>}
      {anonymous && <a className="button" href="/oauth2/authorization/resolve">Sign in</a>}
      {session && list && (
        <>
          <div className="actions"><button type="button" className="secondary" disabled={busy} onClick={signOut}>Sign out</button>
            <button type="button" className="secondary" disabled={busy} onClick={deleteAccount}>Delete Resolve account</button></div>
          <div className="columns">
            <section className="panel" aria-labelledby="new-case">
              <h2 id="new-case">Create a case</h2>
              <form onSubmit={create}>
                <label>Case type<select name="kind"><option value="DELAYED_REFUND">Delayed refund</option><option value="INCORRECT_CHARGE">Incorrect charge</option></select></label>
                <label>Case title<input name="title" required maxLength={120} /></label>
                <label>Merchant<input name="merchant" required maxLength={120} /></label>
                <button type="submit" disabled={busy}>Create case</button>
              </form>
            </section>
            <section className="panel" aria-labelledby="case-list">
              <h2 id="case-list">Case list</h2>
              {list.items.length === 0 ? <p>You haven’t created a case yet.</p> : (
                <ul>{list.items.map(item => (
                  <li key={item.id}><a href={`/case/?id=${item.id}`}>{item.title}</a><br />{item.merchant} · {statuses[item.status]}</li>
                ))}</ul>
              )}
              {list.nextCursor && <button className="secondary" disabled={busy} onClick={more}>Load more cases</button>}
            </section>
          </div>
        </>
      )}
    </>
  );
}
