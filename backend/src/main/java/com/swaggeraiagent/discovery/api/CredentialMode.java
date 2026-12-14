package com.swaggeraiagent.discovery.api;

/** How the platform authenticates to a target service. Configured by administrators, never by the model. */
public enum CredentialMode {
    /** No credentials are sent (public or network-protected non-production services only). */
    NONE,
    /** The end user's validated bearer token is relayed so the service enforces its own authorization. */
    RELAY_USER_TOKEN
}
