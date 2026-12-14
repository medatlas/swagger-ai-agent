import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Composer } from './Composer';

describe('Composer', () => {
  it('sends trimmed text on Enter and clears the input', async () => {
    const onSend = vi.fn().mockResolvedValue(true);
    render(<Composer busy={false} onSend={onSend} onStop={vi.fn()} />);
    const input = screen.getByLabelText('Message');

    await userEvent.type(input, '  status of O-5001  {Enter}');

    expect(onSend).toHaveBeenCalledWith('status of O-5001');
    expect(input).toHaveValue('');
  });

  it('keeps the text when sending fails so the user can retry', async () => {
    const onSend = vi.fn().mockResolvedValue(false);
    render(<Composer busy={false} onSend={onSend} onStop={vi.fn()} />);

    await userEvent.type(screen.getByLabelText('Message'), 'hello{Enter}');

    expect(screen.getByLabelText('Message')).toHaveValue('hello');
  });

  it('inserts a newline on Shift+Enter instead of sending', async () => {
    const onSend = vi.fn().mockResolvedValue(true);
    render(<Composer busy={false} onSend={onSend} onStop={vi.fn()} />);

    await userEvent.type(screen.getByLabelText('Message'), 'a{Shift>}{Enter}{/Shift}b');

    expect(onSend).not.toHaveBeenCalled();
    expect(screen.getByLabelText('Message')).toHaveValue('a\nb');
  });

  it('offers Stop while a turn is running', async () => {
    const onStop = vi.fn();
    render(<Composer busy onSend={vi.fn()} onStop={onStop} />);

    await userEvent.click(screen.getByRole('button', { name: 'Stop' }));

    expect(onStop).toHaveBeenCalled();
  });
});
