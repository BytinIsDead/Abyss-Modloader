package dev.abyssloader.testutil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Static hook used by fixture mods loaded in a child class loader. */
public final class TestHooks {
    public static final List<String> EVENTS = Collections.synchronizedList(new ArrayList<>());

    private TestHooks() {}

    public static void reset() {
        EVENTS.clear();
    }

    public static void record(String event) {
        EVENTS.add(event);
    }
}
