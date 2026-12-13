package dev.felipeflohr.dbeavermcp.catalog;

public enum UnavailableReason {
    NO_DIALECT,
    DRIVER_NOT_FOUND,
    SCRIPT_ERROR,
    CREDENTIALS_NOT_SAVED,
    URL_UNRESOLVED,
    SSH_KEY_NOT_FOUND,
    SSH_CREDENTIALS_NOT_SAVED,
    SSH_AGENT_NOT_FOUND,
    UNEXPECTED_ERROR
}
