/**
 * Agent orchestration: hybrid domain/dynamic agent. Retrieves a bounded set of authorized tools per request and
 * runs an application-controlled tool loop with step, tool-call, time and token budgets. The model only proposes;
 * every call goes through the governed executor.
 */
package com.swaggeraiagent.orchestration;
