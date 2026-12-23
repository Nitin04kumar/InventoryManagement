package com.stockroom;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
		"spring.data.mongodb.auto-index-creation=false"
})
class StockroomApplicationTests {

	@Test
	void contextLoads() {
	}

}
