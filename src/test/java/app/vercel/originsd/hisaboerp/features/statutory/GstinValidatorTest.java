package app.vercel.originsd.hisaboerp.features.statutory;

import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator.GstinDetails;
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

    @Test
    void validatesMod36ChecksumAndExtractsStateNameAndPanAutomatically() {
        String prefix14 = "19ABCDE1234F1Z";
        char validCheck = GstinValidator.computeCheckDigit(prefix14).orElseThrow();
        String strictGstin = prefix14 + validCheck;

        assertThat(GstinValidator.isValid(strictGstin)).isTrue();
        assertThat(GstinValidator.isChecksumValid(strictGstin)).isTrue();
        assertThat(GstinValidator.isValidStrict(strictGstin)).isTrue();
        assertThat(GstinValidator.extractStateCode(strictGstin)).contains("19");
        assertThat(GstinValidator.extractStateName(strictGstin)).contains("West Bengal");
        assertThat(GstinValidator.extractPan(strictGstin)).contains("ABCDE1234F");

        // Tampering check digit preserves syntax match check, fails checksum validation
        char wrongCheck = validCheck == 'A' ? 'B' : 'A';
        String badChecksum = prefix14 + wrongCheck;
        assertThat(GstinValidator.isValid(badChecksum)).isTrue();
        assertThat(GstinValidator.isChecksumValid(badChecksum)).isFalse();
        assertThat(GstinValidator.isValidStrict(badChecksum)).isFalse();

        GstinDetails details = GstinValidator.inspect(" 27aabcu9603r1zn ");
        assertThat(details.formatValid()).isTrue();
        assertThat(details.stateCode()).isEqualTo("27");
        assertThat(details.stateName()).isEqualTo("Maharashtra");
        assertThat(details.pan()).isEqualTo("AABCU9603R");
    }
}
