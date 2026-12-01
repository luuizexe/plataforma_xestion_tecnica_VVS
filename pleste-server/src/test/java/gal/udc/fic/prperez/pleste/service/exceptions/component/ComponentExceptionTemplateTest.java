package gal.udc.fic.prperez.pleste.service.exceptions.component;

import jakarta.ws.rs.core.Response.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ComponentExceptionTemplate Unit Tests")
public class ComponentExceptionTemplateTest {

	@Test
	@DisplayName("Message includes component name in parentheses when name is non-null")
	void testMessageWithNonNullName() {
		ComponentExceptionTemplate ex =
				new ComponentExceptionTemplate(Status.NOT_FOUND, "10", "Pump", "not found");
		assertEquals("Component 10 (Pump) not found", ex.getMessage());
	}

	@Test
	@DisplayName("Message omits parenthesized name when name is null")
	void testMessageWithNullName() {
		ComponentExceptionTemplate ex =
				new ComponentExceptionTemplate(Status.NOT_FOUND, "10", null, "not found");
		assertEquals("Component 10not found", ex.getMessage());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "Sensor-A", "Valvula_01"})
	@DisplayName("Message preserves parameterized component names")
	void testMessageWithParameterizedNames(String name) {
		ComponentExceptionTemplate ex =
				new ComponentExceptionTemplate(Status.NOT_FOUND, "1", name, "not found");
		assertEquals("Component 1 (" + name + ") not found", ex.getMessage());
	}
}
