package net.algomc.globalnet.snitch;

public final class SnitchConfig {
    /** A reinforced block of this type is a snitch. */
    public String snitchBlock = "minecraft:note_block";
    /** A reinforced block of this type is a plug (costs a diamond). */
    public String plugBlock = "minecraft:jukebox";
    /** Snitches watch a cube this many blocks out from the block. */
    public int snitchRadius = 11;
    /** Plugs hear local chat within this many blocks. */
    public int plugRadius = 8;
    /** Entries kept per snitch. */
    public int logLimit = 200;
    /** Members of the snitch's group go to the separate safe log (/snitch safelog) and send no alerts. Plugs ignore their own group. */
    public boolean snitchIgnoresMembers = true;
    public int logPageSize = 10;
}
