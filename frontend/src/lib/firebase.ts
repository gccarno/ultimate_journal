/** Google sign-in for cloud sync. The browser only signs in; it hands the tokens to the local
 * backend, which does the syncing, then signs out here so only one session exists.
 * The config comes from the backend (/api/cloud/status). Firebase is imported lazily: nobody
 * downloads it until they click "Sign in to sync". */

export interface FirebaseWebConfig {
  apiKey: string;
  authDomain: string;
  projectId: string;
  appId: string | null;
}

export interface GoogleSession {
  idToken: string;
  refreshToken: string;
}

export async function signInWithGoogle(config: FirebaseWebConfig): Promise<GoogleSession> {
  const [{ initializeApp, getApps }, { getAuth, GoogleAuthProvider, signInWithPopup, signOut }] = await Promise.all([
    import("firebase/app"),
    import("firebase/auth"),
  ]);
  const app = getApps()[0] ?? initializeApp({ ...config, appId: config.appId ?? undefined });
  const auth = getAuth(app);
  const { user } = await signInWithPopup(auth, new GoogleAuthProvider());
  const session = { idToken: await user.getIdToken(), refreshToken: user.refreshToken };
  await signOut(auth); // local only: the refresh token we hand over stays valid
  return session;
}
