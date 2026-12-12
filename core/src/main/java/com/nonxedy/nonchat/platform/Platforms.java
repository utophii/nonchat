package com.nonxedy.nonchat.platform;

import java.util.ServiceLoader;

public final class Platforms {
    private static volatile ServerPlatform current;

    private Platforms() {}

    public static ServerPlatform current() {
        ServerPlatform platform = current;
        return platform != null ? platform : load();
    }

    private static synchronized ServerPlatform load() {
        if (current == null) {
            var providers = ServiceLoader.load(ServerPlatform.class, Platforms.class.getClassLoader())
                    .stream().toList();
            if (providers.size() != 1) {
                throw new IllegalStateException("Expected one server platform, found "
                        + providers.stream().map(provider -> provider.type().getName()).toList());
            }
            current = providers.getFirst().get();
        }
        return current;
    }

    public static boolean isPaper() {
        // Use a class name so the Spigot jar can detect Paper forks without linking to Paper.
        try {
            Class.forName("io.papermc.paper.event.player.AsyncChatEvent", false, Platforms.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
