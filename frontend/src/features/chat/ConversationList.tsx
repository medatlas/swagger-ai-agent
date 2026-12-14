import { useQuery } from '@tanstack/react-query';
import { NavLink } from 'react-router';
import { useApi } from '../../app/api-context';
import { conversationsKey } from './useChat';

export function ConversationList() {
  const api = useApi();
  const conversations = useQuery({ queryKey: conversationsKey, queryFn: () => api.conversations() });
  return (
    <aside className="sidebar" aria-label="Conversations">
      <NavLink to="/chat" end className="btn primary block">
        New conversation
      </NavLink>
      {conversations.isError && <p className="muted small">Could not load history.</p>}
      <ul className="conversation-list">
        {conversations.data?.map((c) => (
          <li key={c.id}>
            <NavLink to={`/chat/${c.id}`} title={c.title}>
              {c.title || 'Untitled conversation'}
            </NavLink>
          </li>
        ))}
      </ul>
    </aside>
  );
}
