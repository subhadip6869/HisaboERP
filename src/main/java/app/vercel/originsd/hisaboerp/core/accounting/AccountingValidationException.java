package app.vercel.originsd.hisaboerp.core.accounting;

/**
 * Thrown when a voucher or accounting operation violates double-entry or financial integrity rules.
 */
public class AccountingValidationException extends RuntimeException {

    public AccountingValidationException(String message) {
        super(message);
    }

    public AccountingValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
