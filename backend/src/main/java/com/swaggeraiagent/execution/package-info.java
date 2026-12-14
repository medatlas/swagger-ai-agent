/**
 * Governed tool execution: the only component that calls target services. It re-resolves the exact registry
 * contract, re-checks policy, validates arguments against JSON Schema, builds the request from the registered base
 * URL only, propagates identity, validates and redacts the response, and audits every attempt.
 */
package com.swaggeraiagent.execution;
