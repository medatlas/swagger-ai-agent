/**
 * OpenAPI ingestion: fetch, parse, resolve local references, normalize and hash operations, then reconcile them
 * into the registry. A failed run never replaces the last known-good registry state.
 */
package com.swaggeraiagent.ingestion;
