package app.vercel.originsd.hisaboerp.app;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationContextTest {

    @Test
    void bootstrapResolvesOsStandardAppDataDirectory() {
        ApplicationContext context = ApplicationContext.bootstrap();

        assertThat(context.getAppPaths().getAppDataRoot().toString())
                .contains("OriginSD")
                .endsWith("HisaboERP");
        assertThat(context.getDefaultDataDirectory()).isNotNull();
        assertThat(context.getEventBus()).isNotNull();
    }
}
