package com.vengalarao.enterprise_order_platform;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

// Loads the complete Spring Boot application context for the test.
// It creates real controllers, services, repositories, JPA/Hibernate,
// datasource configuration, and other Spring beans.
@SpringBootTest
@ActiveProfiles("test")
class EnterpriseOrderPlatformApplicationTests {

	@Test
	void contextLoads() {
		// If Spring can successfully start the application context,
		// this test passes.
	}

}
