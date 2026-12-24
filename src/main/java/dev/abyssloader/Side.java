package dev.abyssloader;

import com.google.gson.annotations.SerializedName;

import java.util.Locale;

/**
 * The side of the game that is running. Evolved from Rift's
 * {@code org.dimdev.riftloader.Side}.
 */
public enum Side {
    @SerializedName("client") CLIENT,
    @SerializedName("server") SERVER,
    @SerializedName("both") BOTH;

    public boolean includes(Side side) {
        return this == BOTH || this == side;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Side fromName(String name) {
        if (name == null || name.isBlank()) {
            return BOTH;
        }
        switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "client":
            case "clientbound":
                return CLIENT;
            case "server":
            case "serverbound":
            case "dedicated_server":
                return SERVER;
            case "both":
            case "*":
            case "common":
                return BOTH;
            default:
                throw new IllegalArgumentException("Unknown side: " + name);
        }
    }
}
