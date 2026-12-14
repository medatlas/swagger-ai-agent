import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { EvidenceList } from './EvidenceList';
import type { Evidence } from '../../api/types';

const call = (overrides: Partial<Evidence> = {}): Evidence => ({
  capabilityId: 'order-service:getOrder',
  version: 2,
  serviceId: 'order-service',
  operationId: 'getOrder',
  summary: 'Get order details',
  success: true,
  httpStatus: 200,
  errorCode: null,
  durationMs: 120,
  ...overrides,
});

describe('EvidenceList', () => {
  it('renders nothing without evidence', () => {
    const { container } = render(<EvidenceList evidence={[]} />);
    expect(container).toBeEmptyDOMElement();
  });

  it('lists each call with its versioned operation and outcome', () => {
    render(<EvidenceList evidence={[call(), call({ success: false, httpStatus: 0, errorCode: 'UPSTREAM_TIMEOUT', durationMs: 2500 })]} />);

    expect(screen.getByText('Based on 2 API calls (1 failed)')).toBeInTheDocument();
    expect(screen.getAllByText('order-service · getOrder v2')).toHaveLength(2);
    expect(screen.getByText(/UPSTREAM_TIMEOUT/)).toHaveTextContent('2.5 s');
    expect(screen.getByLabelText('failed')).toBeInTheDocument();
  });
});
