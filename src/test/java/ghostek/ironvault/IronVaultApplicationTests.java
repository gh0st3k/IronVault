package ghostek.ironvault;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

// Fails if the application context cannot start: a broken bean, config or migration
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class IronVaultApplicationTests {

    @Test
    void contextLoads() {
    }

}
