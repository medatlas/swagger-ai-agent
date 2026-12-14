import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { useApi } from '../../app/api-context';
import type { ConversationMessage, ConversationView, ProgressEvent } from '../../api/types';

export interface PendingTurn {
  text: string;
  progress: ProgressEvent[];
}

export const conversationKey = (id: string) => ['conversation', id] as const;
export const conversationsKey = ['conversations'] as const;

/**
 * Chat state for one conversation. Persisted messages live in the query cache (the server is the source of
 * truth); only the in-flight turn is local state.
 */
export function useChat(conversationId: string | undefined) {
  const api = useApi();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [pending, setPending] = useState<PendingTurn | null>(null);
  const [error, setError] = useState<unknown>(null);
  const abort = useRef<AbortController | null>(null);

  const conversation = useQuery({
    queryKey: conversationKey(conversationId ?? 'new'),
    queryFn: () => api.conversation(conversationId ?? ''),
    enabled: conversationId !== undefined,
  });

  // Leaving a conversation cancels its in-flight request.
  useEffect(() => () => abort.current?.abort(), [conversationId]);

  const send = useCallback(
    async (text: string): Promise<boolean> => {
      const controller = new AbortController();
      abort.current = controller;
      setError(null);
      setPending({ text, progress: [] });
      try {
        const outcome = await api.chat(text, conversationId ?? null, {
          signal: controller.signal,
          onProgress: (event) => {
            setPending((turn) => (turn ? { ...turn, progress: [...turn.progress, event] } : turn));
          },
        });
        const now = new Date().toISOString();
        const added: ConversationMessage[] = [
          { role: 'user', content: text, status: null, evidence: [], createdAt: now },
          { role: 'assistant', content: outcome.message, status: outcome.status, evidence: outcome.evidence, createdAt: now },
        ];
        queryClient.setQueryData<ConversationView>(conversationKey(outcome.conversationId), (old) => ({
          id: outcome.conversationId,
          title: old?.title ?? text.slice(0, 80),
          messages: [...(old?.messages ?? []), ...added],
        }));
        void queryClient.invalidateQueries({ queryKey: conversationsKey });
        if (conversationId === undefined) {
          void navigate(`/chat/${outcome.conversationId}`, { replace: true });
        }
        return true;
      } catch (e) {
        if (!controller.signal.aborted) {
          setError(e);
        }
        return false;
      } finally {
        setPending(null);
        abort.current = null;
      }
    },
    [api, conversationId, navigate, queryClient],
  );

  const stop = useCallback(() => abort.current?.abort(), []);

  return {
    messages: conversation.data?.messages ?? [],
    title: conversation.data?.title,
    loading: conversation.isLoading,
    loadError: conversation.error,
    pending,
    error,
    send,
    stop,
  };
}
