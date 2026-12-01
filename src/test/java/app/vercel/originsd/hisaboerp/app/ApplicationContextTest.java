package app.vercel.originsd.hisaboerp.app;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationContextTest {

    @Test
    void bootstrapResolvesDefaultHisaboDataDirectory() {
        ApplicationContext context = ApplicationContext.bootstrap();

        Path expected = Path.of(System.getProperty("user.home"), "Documents", "HisaboData");
        assertThat(context.getDefaultDataDirectory()).isEqualTo(expected);
    }
}
