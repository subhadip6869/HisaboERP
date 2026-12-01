package app.vercel.originsd.hisaboerp.core.keyboard;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalculatorEvaluatorTest {

    @Test
    void evaluatesArithmeticExpressionsWithOperatorPrecedence() {
        assertThat(CalculatorEvaluator.evaluate("12500 * 1.18")).isEqualByComparingTo("14750");
        assertThat(CalculatorEvaluator.evaluate("(1000 + 500) * 2 - 300 / 3")).isEqualByComparingTo("2900");
        assertThat(CalculatorEvaluator.evaluate("-250 + 1,000.50")).isEqualByComparingTo("750.50");
    }

    @Test
    void rejectsDivisionByZeroAndMalformedExpressions() {
        assertThatThrownBy(() -> CalculatorEvaluator.evaluate("100 / 0"))
                .isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> CalculatorEvaluator.evaluate("(10 + 5"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
