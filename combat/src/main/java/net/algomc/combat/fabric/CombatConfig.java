package net.algomc.combat.fabric;

public final class CombatConfig {
    /** How long a player-vs-player hit keeps both players in combat. */
    public int combatTagSeconds = 30;
    /** How long the body copy stays after logging out in combat. */
    public int combatLogoutCopySeconds = 180;
    /** How long the body copy stays after logging out out of combat. */
    public int normalLogoutCopySeconds = 30;
    /** How long /logout needs you to stand still without being attacked. */
    public int safeLogoutSeconds = 10;
    /** How far you may drift (blocks) during /logout before it is cancelled. */
    public double safeLogoutMaxMove = 0.5;
}
