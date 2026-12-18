package dev.apoc.companion.squad;

import javax.annotation.Nullable;

/**
 * A player's live ping: what the squad is shown. A tap leaves one, and so does an order from the wheel that is about a
 * spot; a player has one at a time.
 *
 * @param kind    what it landed on
 * @param target  where, and the block or entity
 * @param order   the order it carries; null for a mark only
 * @param givenAt when, in game time
 * @param until   when it goes, in game time
 */
public record Ping(PingKind kind, Target target, @Nullable OrderKind order, long givenAt, long until) {}
