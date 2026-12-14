import { useState, type SubmitEvent, type KeyboardEvent } from 'react';

const MAX_LENGTH = 4000;

interface ComposerProps {
  busy: boolean;
  initialText?: string;
  onSend: (text: string) => Promise<boolean>;
  onStop: () => void;
}

export function Composer({ busy, initialText = '', onSend, onStop }: ComposerProps) {
  const [text, setText] = useState(initialText);
  const trimmed = text.trim();

  const submit = async () => {
    if (!trimmed || busy) {
      return;
    }
    setText('');
    const ok = await onSend(trimmed);
    if (!ok) {
      setText(trimmed); // keep the user's words so they can retry
    }
  };

  const onSubmit = (event: SubmitEvent<HTMLFormElement>) => {
    event.preventDefault();
    void submit();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      void submit();
    }
  };

  return (
    <form className="composer" onSubmit={onSubmit}>
      <label htmlFor="chat-input" className="visually-hidden">
        Message
      </label>
      <textarea
        id="chat-input"
        rows={2}
        maxLength={MAX_LENGTH}
        placeholder="Ask about customers, orders or shipments…"
        value={text}
        onChange={(e) => {
          setText(e.target.value);
        }}
        onKeyDown={onKeyDown}
      />
      {busy ? (
        <button type="button" className="btn" onClick={onStop}>
          Stop
        </button>
      ) : (
        <button type="submit" className="btn primary" disabled={!trimmed}>
          Send
        </button>
      )}
    </form>
  );
}
