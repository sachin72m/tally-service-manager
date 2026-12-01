package com.tally.backgroundservice.model;

/**
 * One Tally company.
 *
 * @param code   company code sent by the developer team's API (example: "C001")
 * @param name   company name, for display only
 * @param number Tally company number used in /LOAD:<number> (example: "00009")
 *
 * A record is an immutable data holder: once created, its values never change.
 * Jackson reads and writes records directly, so no extra annotations are needed.
 * "number" is a String (not int) so leading zeros such as "00009" are kept.
 */
public record Company(String code, String name, String number) {
}
