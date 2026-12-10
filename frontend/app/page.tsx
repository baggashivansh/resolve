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
      <div className="actions">
        <a className="button" href="/oauth2/authorization/resolve">Sign in</a>
        <a href="/demo/">Try the synthetic demo (no account needed)</a>
        <a href="/evidence/">View engineering evidence</a>
      </div>
    </>
  );
}
