export function Landing({ error, onSignIn }: { error: string | undefined; onSignIn: () => void }) {
  return (
    <div className="landing">
      <div className="landing-card">
        <img src="/favicon.svg" alt="" width={48} height={48} />
        <h1>Swagger AI Agent</h1>
        <p>
          Ask business questions in plain language. The agent answers by calling your organization&apos;s approved
          APIs, with your permissions, and shows which services it used.
        </p>
        {error && (
          <div className="banner error" role="alert">
            Sign-in failed: {error}
          </div>
        )}
        <button type="button" className="btn primary" onClick={onSignIn}>
          Sign in
        </button>
      </div>
    </div>
  );
}
