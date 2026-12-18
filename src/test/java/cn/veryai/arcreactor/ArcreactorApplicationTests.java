package cn.veryai.arcreactor;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// This context test has no isolated MySQL database and must not migrate the developer's schema.
@SpringBootTest(properties = "spring.flyway.enabled=false")
class ArcreactorApplicationTests {

    @Test
    void contextLoads() {
    }

}
