package app.vercel.originsd.hisaboerp.features.statutory;

import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GstinValidatorTest {

    @Test
    void validatesStandard15CharIndianGstinAndExtractsStateCode() {
        assertThat(GstinValidator.isValid("19ABCDE1234F1Z5")).isTrue();
        assertThat(GstinValidator.extractStateCode("19ABCDE1234F1Z5")).contains("19");
        assertThat(GstinValidator.isValid("INVALID")).isFalse();
        assertThat(GstinValidator.extractStateCode("INVALID")).isEmpty();
    }
}
