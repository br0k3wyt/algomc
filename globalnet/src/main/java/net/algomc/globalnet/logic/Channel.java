package net.algomc.globalnet.logic;

public enum Channel {
    NOTICES, ADMIN, GLOBAL, LOCAL, GROUP;

    /** Key used in mute lists; groups use "group:&lt;id&gt;". */
    public String muteKey() {
        return name().toLowerCase();
    }

    public static String groupKey(int groupId) {
        return "group:" + groupId;
    }
}
