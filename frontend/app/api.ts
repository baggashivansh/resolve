export type Kind = "DELAYED_REFUND" | "INCORRECT_CHARGE";
export type Status = "OPEN" | "WAITING_FOR_MERCHANT" | "CLOSED";
export type Case = { id: string; kind: Kind; title: string; merchant: string; status: Status; followUpOn: string | null };
export type Session = { accountId: string; csrfToken: string };
export type CaseList = { items: Case[]; nextCursor: string | null };

export const statuses: Record<Status, string> = {
  OPEN: "Open", WAITING_FOR_MERCHANT: "Waiting for merchant", CLOSED: "Closed",
};

export class RequestError extends Error {
  constructor(readonly status: number) {
    super(({
      400: "Check the information you entered and try again.",
      401: "Your session has ended. Sign in to continue.",
      403: "This request was refused. Refresh the page and try again.",
      404: "This case is unavailable.",
      409: "The case or request conflicts with its current state.",
      412: "This case changed. Reload it before saving again.",
      413: "This upload or request is too large. Reduce its size and try again.",
      422: "Check the required fields and try again.",
      429: "Too many requests. Wait a moment and try again.",
    } as Record<number, string>)[status] ?? "The request failed. Try again.");
  }
}

export async function request<T>(path: string, options?: RequestInit) {
  const response = await fetch(path, { cache: "no-store", ...options });
  if (!response.ok) throw new RequestError(response.status);
  return { data: (response.status === 204 ? undefined : await response.json()) as T,
    version: response.headers.get("ETag"), csrf: response.headers.get("X-CSRF-TOKEN") };
}

export function message(error: unknown) {
  return error instanceof RequestError ? error.message : "Connection unavailable. Try again.";
}
