import { QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { CloudStatus } from "../types";
import { newClient } from "../test-utils";
import { CloudSync } from "./CloudSync";

const firebase = { apiKey: "k", authDomain: "p.firebaseapp.com", projectId: "p", appId: "1:2:web:3" };

function status(over: Partial<CloudStatus> = {}): CloudStatus {
  return { configured: true, connected: false, email: null, lastSync: null, lastError: null, pending: 0,
    syncing: false, firebase, ...over };
}

type Handler = (url: string, init?: RequestInit) => { status?: number; body?: unknown };

function mockFetch(handler: Handler) {
  const calls: { url: string; method: string; body?: unknown }[] = [];
  vi.stubGlobal("fetch", vi.fn(async (url: string, init?: RequestInit) => {
    calls.push({ url, method: init?.method ?? "GET", body: init?.body ? JSON.parse(String(init.body)) : undefined });
    const { status: code = 200, body } = handler(url, init);
    return new Response(code === 204 ? null : JSON.stringify(body), {
      status: code, headers: { "Content-Type": "application/json" },
    });
  }));
  return calls;
}

function renderSync(props: Parameters<typeof CloudSync>[0] = {}) {
  return render(<QueryClientProvider client={newClient()}><CloudSync hostname="localhost" {...props} /></QueryClientProvider>);
}

afterEach(() => vi.unstubAllGlobals());

describe("CloudSync", () => {
  it("renders nothing when cloud sync isn't configured", async () => {
    const calls = mockFetch(() => ({ body: status({ configured: false, firebase: null }) }));
    const { container } = renderSync();
    await waitFor(() => expect(calls.length).toBeGreaterThan(0));
    expect(container).toBeEmptyDOMElement();
  });

  it("points to localhost when opened on 127.0.0.1", async () => {
    mockFetch(() => ({ body: status() }));
    renderSync({ hostname: "127.0.0.1" });
    const link = await screen.findByRole("link", { name: /open localhost:\d+ to sign in/i });
    expect(link.getAttribute("href")).toMatch(/^http:\/\/localhost:\d+\//);
    expect(screen.queryByRole("button", { name: /sign in to sync/i })).toBeNull();
  });

  it("signs in, hands the tokens to the backend, then syncs", async () => {
    let connected = false;
    const calls = mockFetch((url, init) => {
      if (url === "/api/cloud/session" && init?.method === "POST") {
        connected = true;
        return { body: status({ connected: true, email: "me@example.com" }) };
      }
      if (url === "/api/cloud/sync") return { body: { pushed: {}, pulled: {}, status: status({ connected: true }) } };
      return { body: status({ connected }) };
    });
    const signIn = vi.fn(async () => ({ idToken: "id", refreshToken: "rt" }));
    renderSync({ signIn });
    fireEvent.click(await screen.findByRole("button", { name: /sign in to sync/i }));
    await waitFor(() => expect(calls.some((c) => c.url === "/api/cloud/sync")).toBe(true));
    expect(signIn).toHaveBeenCalledWith(firebase);
    const session = calls.find((c) => c.url === "/api/cloud/session");
    expect(session?.body).toEqual({ idToken: "id", refreshToken: "rt" });
    expect(calls.findIndex((c) => c.url === "/api/cloud/session"))
      .toBeLessThan(calls.findIndex((c) => c.url === "/api/cloud/sync"));
  });

  it("shows pending changes and syncs on demand", async () => {
    const calls = mockFetch((url) => url === "/api/cloud/sync"
      ? { body: { pushed: {}, pulled: {}, status: status({ connected: true }) } }
      : { body: status({ connected: true, email: "me@example.com", pending: 2, lastSync: new Date().toISOString() }) });
    renderSync();
    expect(await screen.findByText("2 to upload")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Sync now" }));
    await waitFor(() => expect(calls.some((c) => c.url === "/api/cloud/sync" && c.method === "POST")).toBe(true));
    expect(screen.getByRole("button", { name: "Sign out" })).toBeTruthy();
  });

  it("shows the error when a sync is refused", async () => {
    mockFetch((url) => url === "/api/cloud/sync"
      ? { status: 401, body: { detail: "Cloud session expired; sign in again" } }
      : { body: status({ connected: true }) });
    renderSync();
    fireEvent.click(await screen.findByRole("button", { name: "Sync now" }));
    expect((await screen.findByRole("alert")).textContent).toMatch(/sign in again/);
  });
});
