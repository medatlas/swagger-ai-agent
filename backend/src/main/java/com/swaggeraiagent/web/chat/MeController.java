package com.swaggeraiagent.web.chat;

import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.web.support.CallerResolver;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Identity as the backend sees it; the SPA uses it for role-based navigation (never for authorization). */
@RestController
class MeController {

    private final CallerResolver callers;

    MeController(CallerResolver callers) {
        this.callers = callers;
    }

    @GetMapping("/api/v1/me")
    MeResponse me(Authentication authentication) {
        Caller caller = callers.resolve(authentication);
        return new MeResponse(caller.subject(), caller.tenant(), new TreeSet<>(caller.roles()));
    }

    record MeResponse(String username, String tenant, Set<String> roles) {
    }
}
