import type { ProgressEvent, ProgressStage } from '../../api/types';

const LABEL: Record<ProgressStage, string> = {
  RETRIEVING: 'Finding relevant capabilities',
  TOOLS_SELECTED: 'Selected capabilities',
  THINKING: 'Planning',
  CALLING_TOOL: 'Calling API',
  TOOL_COMPLETED: 'API call finished',
  COMPOSING: 'Writing the answer',
};

/** Live trace of the agent's steps for the in-flight turn. */
export function ProgressView({ progress }: { progress: ProgressEvent[] }) {
  const current = progress.at(-1);
  return (
    <article className="message from-agent pending" aria-live="polite">
      <div className="message-meta">
        <span>Agent</span>
      </div>
      <div className="progress-current">
        <span className="spinner-dot" aria-hidden="true" />
        {current ? LABEL[current.stage] : 'Starting'}…
      </div>
      {progress.length > 0 && (
        <ol className="progress-steps">
          {progress.map((event, index) => (
            <li key={index}>
              <span className="muted">{LABEL[event.stage]}</span>
              {event.message && <> — {event.message}</>}
            </li>
          ))}
        </ol>
      )}
    </article>
  );
}
