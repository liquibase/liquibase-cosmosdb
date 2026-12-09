package liquibase.ext.cosmosdb.controlplane;

/**
 * A control plane operation could not be performed. The message is meant to be shown to the user as is.
 */
public class ControlPlaneException extends RuntimeException {

    public ControlPlaneException(final String message) {
        super(message);
    }

    public ControlPlaneException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
