"use client";

import { Suspense } from "react";
import { useSearchParams } from "next/navigation";

function SignInFeedback() {
  return useSearchParams().get("signIn") === "failed"
    ? <p role="alert">Sign-in could not be completed. Please try again.</p>
    : null;
}

export default function Home() {
  return (
    <>
      <h1>Resolve a merchant grievance</h1>
      <p>Prepare a complaint about a delayed refund or an incorrect merchant charge. Add evidence, review the facts and download a package to share.</p>
      <Suspense fallback={null}><SignInFeedback /></Suspense>
      <div className="columns entry-options">
        <section className="panel" aria-labelledby="workspace-heading">
          <h2 id="workspace-heading">Your case workspace</h2>
          <p>Sign in to create a case, review its evidence, or pick up where you left off.</p>
          <a className="button" href="/oauth2/authorization/resolve">Sign in</a>
        </section>
        <section className="panel" aria-labelledby="sample-heading">
          <h2 id="sample-heading">Explore a sample case</h2>
          <p>See how a fictional refund dispute becomes a complaint package. No account needed.</p>
          <a className="button secondary" href="/demo/">Try the synthetic demo</a>
        </section>
      </div>
    </>
  );
}
