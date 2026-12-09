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
      <p>Keep track of a delayed refund or an incorrect merchant charge. Create a private case and record when to follow up.</p>
      <Suspense fallback={null}><SignInFeedback /></Suspense>
      <div className="actions">
        <a className="button" href="/oauth2/authorization/resolve">Sign in</a>
        <a href="/evidence/">View engineering evidence</a>
      </div>
    </>
  );
}
