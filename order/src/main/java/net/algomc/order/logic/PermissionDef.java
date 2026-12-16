package net.algomc.order.logic;

/** A permission a module registers, with the lowest rank that has it by default. Owners always have every permission. */
public record PermissionDef(String id, String name, String description, Rank defaultMinimum) {}
