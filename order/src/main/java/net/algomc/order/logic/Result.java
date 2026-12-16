package net.algomc.order.logic;

/** Outcome of a group action: success flag plus a message to show the player. */
public record Result(boolean ok, String message) {
    public static Result ok(String message) {
        return new Result(true, message);
    }

    public static Result fail(String message) {
        return new Result(false, message);
    }
}
