package ca.zishulin.ledger.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {
    private Money() {
    }

    /** API amounts always show two decimals. Input is validated, so no rounding can be needed. */
    public static BigDecimal display(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
