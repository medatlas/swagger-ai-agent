import { useEffect, useRef, useState } from 'react';
import { useParams } from 'react-router';
import { ErrorBanner } from '../../components/ErrorBanner';
import { Spinner } from '../../components/Spinner';
import { Composer } from './Composer';
import { ConversationList } from './ConversationList';
import { MessageView } from './MessageView';
import { ProgressView } from './ProgressView';
import { useChat } from './useChat';

const SUGGESTIONS = [
  'What is the status of order O-5001?',
  'Can order O-5002 still be cancelled?',
  "Show Jane Cooper's recent orders",
  'Where is shipment S-9001 right now?',
];

export function ChatPage() {
  const { conversationId } = useParams();
  const chat = useChat(conversationId);
  const [suggestion, setSuggestion] = useState<string | null>(null);
  const bottom = useRef<HTMLDivElement>(null);

  useEffect(() => {
    bottom.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [chat.messages.length, chat.pending?.progress.length]);

  const empty = chat.messages.length === 0 && !chat.pending && !chat.loading;

  return (
    <div className="chat-layout">
      <ConversationList />
      <section className="chat">
        <div className="chat-scroll" role="log" aria-label="Conversation">
          {chat.loading && <Spinner label="Loading conversation…" />}
          {chat.loadError && <ErrorBanner error={chat.loadError} />}
          {empty && (
            <div className="chat-empty">
              <h1>What would you like to know?</h1>
              <p className="muted">
                The agent answers using approved, read-only business APIs — with your permissions.
              </p>
              <div className="suggestions">
                {SUGGESTIONS.map((s) => (
                  <button key={s} type="button" className="chip" onClick={() => setSuggestion(s)}>
                    {s}
                  </button>
                ))}
              </div>
            </div>
          )}
          {chat.messages.map((message, index) => (
            <MessageView key={`${message.createdAt}-${index}`} message={message} />
          ))}
          {chat.pending && (
            <>
              <MessageView
                message={{ role: 'user', content: chat.pending.text, status: null, evidence: [], createdAt: '' }}
              />
              <ProgressView progress={chat.pending.progress} />
            </>
          )}
          {chat.error !== null && <ErrorBanner error={chat.error} />}
          <div ref={bottom} />
        </div>
        <Composer
          key={`${conversationId ?? 'new'}-${suggestion ?? ''}`}
          busy={chat.pending !== null}
          {...(suggestion ? { initialText: suggestion } : {})}
          onSend={chat.send}
          onStop={chat.stop}
        />
      </section>
    </div>
  );
}
