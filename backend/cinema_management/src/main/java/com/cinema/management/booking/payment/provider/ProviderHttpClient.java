package com.cinema.management.booking.payment.provider;

import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.cinema.management.common.ApiException;

public class ProviderHttpClient {

	private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
			+ "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

	private final RestClient restClient;

	public ProviderHttpClient(RestClient.Builder restClientBuilder) {
		this.restClient = restClientBuilder
				.defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
				.defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
				.build();
	}

	Map<String, Object> post(String endpoint, Map<String, Object> body, String provider) {
		try {
			Map<String, Object> response = restClient.post()
					.uri(endpoint)
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.body(new ParameterizedTypeReference<>() {
					});
			if (response == null) {
				throw new ApiException(HttpStatus.BAD_GATEWAY, provider + " trả về phản hồi rỗng");
			}
			return response;
		} catch (RestClientException exception) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "Không thể kết nối cổng thanh toán " + provider);
		}
	}
}
