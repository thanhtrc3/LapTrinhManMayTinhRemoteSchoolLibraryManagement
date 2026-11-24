package com.library.client.net;

import com.library.common.net.RealtimeEvent;

@FunctionalInterface
public interface RealtimeListener {
    void onEvent(RealtimeEvent event);
}
