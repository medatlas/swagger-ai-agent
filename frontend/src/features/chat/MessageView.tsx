import type { ConversationMessage } from '../../api/types';
import { OutcomeBadge } from '../../components/Badge';
import { EvidenceList } from './EvidenceList';

export function MessageView({ message }: { message: ConversationMessage }) {
  const fromUser = message.role === 'user';
  return (
    <article className={`message ${fromUser ? 'from-user' : 'from-agent'}`}>
      <div className="message-meta">
        <span>{fromUser ? 'You' : 'Agent'}</span>
        {!fromUser && <OutcomeBadge status={message.status} />}
      </div>
      <div className="message-body">{message.content}</div>
      {!fromUser && <EvidenceList evidence={message.evidence} />}
    </article>
  );
}
