package hu.bme.sch.cmsch.service

/**
 * Thrown when the logged-in principal's user row is missing from the database,
 * e.g. after the database was reset while the browser kept its session.
 */
class UserNoLongerExistsException(val internalId: String) :
    RuntimeException("User with internalId '$internalId' no longer exists")
