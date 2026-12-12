package dev.felipeflohr.dbeavermcp.catalog;

public enum UnavailableReason {
    NO_DIALECT,
    DRIVER_NOT_FOUND,
    SCRIPT_ERROR,
    CREDENTIALS_NOT_SAVED,
    URL_UNRESOLVED,
    SSH_NOT_SUPPORTED,
    UNEXPECTED_ERROR
}
