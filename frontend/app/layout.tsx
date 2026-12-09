import type { Metadata } from "next";
import Link from "next/link";
import type { ReactNode } from "react";
import "./globals.css";

export const metadata: Metadata = {
  title: { default: "Resolve", template: "%s · Resolve" },
  description: "A workspace for delayed merchant refunds and incorrect charges.",
};

export default function Layout({ children }: { children: ReactNode }) {
  return (
    <html lang="en-IN">
      <body>
        <a className="skip" href="#main">Skip to main content</a>
        <header>
          <nav aria-label="Main navigation">
            <Link className="brand" href="/" prefetch={false}>Resolve</Link>
            <div><a href="/cases/">Cases</a><a href="/evidence/">Engineering evidence</a></div>
          </nav>
        </header>
        <main id="main">{children}</main>
      </body>
    </html>
  );
}
