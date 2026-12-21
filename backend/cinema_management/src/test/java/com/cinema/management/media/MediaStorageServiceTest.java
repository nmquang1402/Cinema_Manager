package com.cinema.management.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.cinema.management.common.ApiException;

class MediaStorageServiceTest {

	private static final String CLOUD_NAME = "test-cloud";

	private MockRestServiceServer mockServer;
	private MediaStorageService service;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		mockServer = MockRestServiceServer.bindTo(builder).build();
		service = new MediaStorageService(
				"uploads",
				CLOUD_NAME,
				"123456789",
				"test-secret",
				"cinema/posters",
				builder);
	}

	@Test
	void uploadsImageToCloudinaryAndReturnsSecureUrl() {
		mockServer.expect(requestTo("https://api.cloudinary.com/v1_1/test-cloud/image/upload"))
				.andRespond(withSuccess("""
						{"secure_url":"https://res.cloudinary.com/test-cloud/image/upload/v1/cinema/posters/abc.jpg","public_id":"cinema/posters/abc"}
						""", MediaType.APPLICATION_JSON));
		MockMultipartFile file = new MockMultipartFile(
				"file", "poster.jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2});

		Map<String, Object> result = service.store(file);

		assertEquals("https://res.cloudinary.com/test-cloud/image/upload/v1/cinema/posters/abc.jpg", result.get("url"));
		assertEquals("cinema/posters/abc", result.get("fileName"));
		assertEquals("image/jpeg", result.get("contentType"));
		mockServer.verify();
	}

	@Test
	void rejectsUnsupportedMediaTypeBeforeCallingCloudinary() {
		MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", new byte[] {1});

		ApiException exception = assertThrows(ApiException.class, () -> service.store(file));

		assertEquals(415, exception.getStatus().value());
	}

	@Test
	void signsCloudinaryParamsWithApiSecret() throws Exception {
		String signature = MediaStorageService.cloudinarySignature(
				Map.of("folder", "cinema/posters", "timestamp", "1700000000"), "test-secret");
		String expected = sha1Hex("folder=cinema/posters&timestamp=1700000000test-secret");
		assertEquals(expected, signature);
	}

	private static String sha1Hex(String value) throws Exception {
		byte[] digest = MessageDigest.getInstance("SHA-1").digest(value.getBytes(StandardCharsets.UTF_8));
		return java.util.HexFormat.of().formatHex(digest);
	}
}
