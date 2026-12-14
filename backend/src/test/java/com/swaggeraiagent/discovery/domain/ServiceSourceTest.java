package com.swaggeraiagent.discovery.domain;

import static com.swaggeraiagent.support.Fixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.PlatformException;
import org.junit.jupiter.api.Test;

class ServiceSourceTest {

    @Test
    void normalizesTheBaseUrl() {
        ServiceSource source = create("https://orders.internal/api", "/v3/api-docs");
        assertThat(source.baseUrl()).hasToString("https://orders.internal/api/");

        ServiceSource updated = source.update("Orders v2", "https://orders.internal", "/v3/api-docs/orders",
                "order-management", CredentialMode.NONE, false, NOW.plusSeconds(1));
        assertThat(updated.createdAt()).isEqualTo(NOW);
        assertThat(updated.enabled()).isFalse();
    }

    @Test
    void rejectsUnsafeRegistrations() {
        assertThatThrownBy(() -> create("file:///etc/passwd", "/x")).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> create("https://user:pw@orders.internal", "/x"))
                .isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> create("https://orders.internal?x=1", "/x")).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> create("not a url", "/x")).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> create("", "/x")).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> create("https://orders.internal", "v3/api-docs"))
                .isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> create("https://orders.internal", "/../secrets"))
                .isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> ServiceSource.create(ServiceId.of("orders"), " ", "https://o", "/x", "orders",
                CredentialMode.NONE, true, NOW)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> ServiceSource.create(ServiceId.of("orders"), "Orders", "https://o", "/x", "Bad Domain",
                CredentialMode.NONE, true, NOW)).isInstanceOf(PlatformException.class);
    }

    private static ServiceSource create(String baseUrl, String specPath) {
        return ServiceSource.create(ServiceId.of("order-service"), "Orders", baseUrl, specPath, "order-management",
                CredentialMode.RELAY_USER_TOKEN, true, NOW);
    }
}
