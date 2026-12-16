package net.algomc.globalnet.fabric;

public final class ChatConfig {
    /** Radius of local chat and of overhearing any message. */
    public double localRadius = 128;
    /** Channel new players talk in: LOCAL or GLOBAL. */
    public String defaultChannel = "LOCAL";
    /** Whether staff (Admin channel) messages can be overheard by nearby players. */
    public boolean adminOverhearable = false;
}
