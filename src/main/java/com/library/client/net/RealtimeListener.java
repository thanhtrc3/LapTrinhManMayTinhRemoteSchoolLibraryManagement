package com.library.client.net;

import com.library.common.net.RealtimeEvent;

import java.io.IOException;

@FunctionalInterface
public interface RealtimeListener {
    void onEvent(RealtimeEvent event);

    default void onDisconnected(IOException cause) {
    }
}
