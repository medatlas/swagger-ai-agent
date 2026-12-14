/**
 * Capability indexing: builds one sanitized semantic document per active, approved capability version and keeps
 * the vector index in step with the registry through the transactional outbox. The index is fully rebuildable.
 */
package com.swaggeraiagent.indexing;
