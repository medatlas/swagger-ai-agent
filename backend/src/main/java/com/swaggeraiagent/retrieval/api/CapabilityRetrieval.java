package com.swaggeraiagent.retrieval.api;

import com.swaggeraiagent.shared.domain.Caller;
import java.util.List;

/** Published retrieval API. Returns only candidates the caller may execute right now. */
public interface CapabilityRetrieval {

    List<RetrievedCapability> retrieve(Caller caller, String intent, int limit);
}
