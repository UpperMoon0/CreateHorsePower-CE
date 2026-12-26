package net.steampn.createhorsepower.compat.kubejs;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProfileIdTest {
    @Test
    void badScriptIdsReportTheRegistrationTypeAndInput() {
        for (String id : new String[]{null, "minecraft:", "bad id"}) {
            var failure = assertThrows(IllegalArgumentException.class,
                    () -> KubeJSProfileRegistry.profileId("block tag", id));
            assertTrue(failure.getMessage().contains("block tag"));
            assertTrue(failure.getMessage().contains(String.valueOf(id)));
        }
        assertEquals("minecraft:cow", KubeJSProfileRegistry.profileId("entity", "cow").toString());
    }
}
