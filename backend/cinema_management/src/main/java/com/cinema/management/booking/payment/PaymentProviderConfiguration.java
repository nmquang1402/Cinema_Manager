package com.cinema.management.booking.payment;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
public class PaymentProviderConfiguration {

	@Bean
	RestClient.Builder paymentRestClientBuilder() {
		return RestClient.builder();
	}
}
