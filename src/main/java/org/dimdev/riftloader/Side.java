package org.dimdev.riftloader;

import com.google.gson.annotations.SerializedName;

/**
 * Legacy Rift side enum kept for {@code riftmod.json} compatibility.
 *
 * @deprecated use {@link dev.abyssloader.Side}
 */
@Deprecated
public enum Side {
    @SerializedName("client") CLIENT,
    @SerializedName("server") SERVER,
    @SerializedName("both") BOTH;

    public boolean includes(Side side) {
        return this == BOTH || this == side;
    }

    public dev.abyssloader.Side toAbyss() {
        switch (this) {
            case CLIENT:
                return dev.abyssloader.Side.CLIENT;
            case SERVER:
                return dev.abyssloader.Side.SERVER;
            default:
                return dev.abyssloader.Side.BOTH;
        }
    }

    public static Side fromAbyss(dev.abyssloader.Side side) {
        if (side == null) {
            return BOTH;
        }
        switch (side) {
            case CLIENT:
                return CLIENT;
            case SERVER:
                return SERVER;
            default:
                return BOTH;
        }
    }
}
