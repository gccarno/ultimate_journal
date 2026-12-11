import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { ApiError, cloudConnect, cloudDisconnect, cloudStatus, cloudSync } from "../api";
import { signInWithGoogle, type FirebaseWebConfig, type GoogleSession } from "../lib/firebase";
import type { CloudStatus } from "../types";

interface Props {
  signIn?: (config: FirebaseWebConfig) => Promise<GoogleSession>;
  hostname?: string;
}

const STATUS_KEY = ["cloud-status"];

function ago(iso: string, now = Date.now()): string {
  const min = Math.round((now - Date.parse(iso)) / 60000);
  if (min < 1) return "just now";
  if (min < 60) return `${min} min ago`;
  const h = Math.round(min / 60);
  if (h < 24) return `${h} h ago`;
  return `${Math.round(h / 24)} d ago`;
}

function message(e: unknown): string {
  if (e instanceof ApiError) return e.detail;
  if (e instanceof Error) return e.message;
  return String(e);
}

/** Sign-in and sync control in the nav. Renders nothing until cloud sync is configured. */
export function CloudSync({ signIn = signInWithGoogle, hostname = location.hostname }: Props) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const { data: s } = useQuery({ queryKey: STATUS_KEY, queryFn: cloudStatus, refetchInterval: 60_000 });

  const afterSync = (status: CloudStatus) => {
    qc.setQueryData(STATUS_KEY, status);
    // Pulled changes may touch any page.
    void qc.invalidateQueries({ predicate: (q) => q.queryKey[0] !== STATUS_KEY[0] });
  };

  const sync = useMutation({
    mutationFn: cloudSync,
    onMutate: () => setError(null),
    onSuccess: (r) => afterSync(r.status),
    onError: (e) => { setError(message(e)); void qc.invalidateQueries({ queryKey: STATUS_KEY }); },
  });

  const connect = useMutation({
    mutationFn: async (config: FirebaseWebConfig) => cloudConnect(await signIn(config)),
    onMutate: () => setError(null),
    onSuccess: (status) => { qc.setQueryData(STATUS_KEY, status); sync.mutate(); },
    onError: (e) => setError(message(e)),
  });

  const disconnect = useMutation({
    mutationFn: cloudDisconnect,
    onSuccess: () => void qc.invalidateQueries({ queryKey: STATUS_KEY }),
  });

  if (!s?.configured || !s.firebase) return null;
  const alert = error ? <p className="cloud-error" role="alert">{error}</p> : null;

  if (!s.connected) {
    if (hostname === "127.0.0.1") {
      const port = location.port || "80";
      const href = `http://localhost:${port}${location.pathname}`;
      // Firebase authorizes localhost for sign-in, not 127.0.0.1.
      return <div className="cloud"><a href={href}>{`Open localhost:${port} to sign in`}</a></div>;
    }
    return (
      <div className="cloud">
        <button type="button" className="quiet" disabled={connect.isPending}
          onClick={() => connect.mutate(s.firebase as FirebaseWebConfig)}>
          {connect.isPending ? "Signing in…" : "Sign in to sync"}
        </button>
        {alert}
      </div>
    );
  }

  const busy = s.syncing || sync.isPending;
  const line = busy ? "Syncing…" : error || s.lastError ? "Sync failed" : s.lastSync ? `Synced ${ago(s.lastSync)}` : "Not synced yet";
  return (
    <div className="cloud" title={s.email ?? undefined}>
      <span className="cloud-line">{line}</span>
      {s.pending > 0 && <span className="cloud-pending">{s.pending} to upload</span>}
      <button type="button" className="quiet" disabled={busy} onClick={() => sync.mutate()}>Sync now</button>
      <button type="button" className="quiet" onClick={() => disconnect.mutate()}>Sign out</button>
      {alert ?? (s.lastError && !busy ? <p className="cloud-error" role="alert">{s.lastError}</p> : null)}
    </div>
  );
}
