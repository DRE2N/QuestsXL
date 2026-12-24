package de.erethon.hermes;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HermesDebugLoginTest {

    private static final InetSocketAddress LOCAL = new InetSocketAddress("127.0.0.1", 5000);
    private static final InetSocketAddress REMOTE = new InetSocketAddress("192.0.2.7", 5000);

    @Test
    void staysOffByDefault() {
        assertFalse(login("127.0.0.1", null).accepts(LOCAL));
    }

    @Test
    void acceptsOnlyVisitorsFromTheSameComputer() {
        assertTrue(login("127.0.0.1", true).accepts(LOCAL));
        assertFalse(login("127.0.0.1", true).accepts(REMOTE));
    }

    @Test
    void isIgnoredOnServersOthersCanReach() {
        assertFalse(login("0.0.0.0", true).accepts(LOCAL));
        assertFalse(login("", true).accepts(LOCAL));
        assertFalse(login("192.0.2.1", true).accepts(LOCAL));
    }

    private static HermesDebugLogin login(String host, Boolean enabled) {
        YamlConfiguration config = new YamlConfiguration();
        config.set("host", host);
        config.set("debug.loginWithoutPassword", enabled);
        return HermesDebugLogin.fromConfig(config, Logger.getAnonymousLogger());
    }
}
