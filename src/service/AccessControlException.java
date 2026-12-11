package service;

/**
 * AccessControlException — thrown when a user attempts an action outside their role or ownership scope.
 */
public class AccessControlException extends SecurityException {
    public AccessControlException(String message) {
        super(message);
    }
}
