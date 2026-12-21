package com.cinema.management.media;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

import com.cinema.management.common.ApiException;

@Service
public class MediaStorageService {

	private static final long IMAGE_MAX_SIZE = 10L * 1024 * 1024;
	private static final long VIDEO_MAX_SIZE = 100L * 1024 * 1024;
	private static final String CLOUDINARY_BASE_URL = "https://api.cloudinary.com/v1_1/";
	private static final Map<String, String> EXTENSIONS = Map.of(
			"image/jpeg", ".jpg",
			"image/png", ".png",
			"image/webp", ".webp",
			"video/mp4", ".mp4",
			"video/webm", ".webm");

	private final Path directory;
	private final String cloudName;
	private final String apiKey;
	private final String apiSecret;
	private final String folder;
	private final RestClient restClient;

	public MediaStorageService(
			@Value("${app.media.directory:uploads}") String directory,
			@Value("${app.media.cloudinary.cloud-name:}") String cloudName,
			@Value("${app.media.cloudinary.api-key:}") String apiKey,
			@Value("${app.media.cloudinary.api-secret:}") String apiSecret,
			@Value("${app.media.cloudinary.folder:}") String folder,
			RestClient.Builder restClientBuilder) {
		this.directory = Path.of(directory).toAbsolutePath().normalize();
		this.cloudName = cloudName == null ? "" : cloudName.trim();
		this.apiKey = apiKey == null ? "" : apiKey.trim();
		this.apiSecret = apiSecret == null ? "" : apiSecret.trim();
		this.folder = folder == null ? "" : folder.trim();
		this.restClient = restClientBuilder.build();
	}

	public Map<String, Object> store(MultipartFile file) {
		if (file.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Tệp tải lên đang trống");
		}
		String contentType = file.getContentType();
		String extension = EXTENSIONS.get(contentType);
		if (extension == null) {
			throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Chỉ hỗ trợ ảnh JPEG/PNG/WebP hoặc video MP4/WebM");
		}
		long maxSize = contentType.startsWith("image/") ? IMAGE_MAX_SIZE : VIDEO_MAX_SIZE;
		if (file.getSize() > maxSize) {
			throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Tệp vượt quá dung lượng cho phép");
		}
		if (cloudinaryConfigured()) {
			return storeOnCloudinary(file, contentType, contentType.startsWith("image/") ? "image" : "video");
		}
		return storeLocally(file, extension, contentType);
	}

	private boolean cloudinaryConfigured() {
		return StringUtils.hasText(cloudName) && StringUtils.hasText(apiKey) && StringUtils.hasText(apiSecret);
	}

	private Map<String, Object> storeOnCloudinary(MultipartFile file, String contentType, String resourceType) {
		byte[] bytes;
		try {
			bytes = file.getBytes();
		} catch (IOException exception) {
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc tệp tải lên");
		}
		long timestamp = Instant.now().getEpochSecond();
		Map<String, String> signedParams = new TreeMap<>();
		if (StringUtils.hasText(folder)) {
			signedParams.put("folder", folder);
		}
		signedParams.put("timestamp", Long.toString(timestamp));
		String signature = cloudinarySignature(signedParams, apiSecret);

		MultiValueMap<String, Object> multipart = new LinkedMultiValueMap<>();
		multipart.add("file", new NamedByteArrayResource(bytes, "upload"));
		multipart.add("api_key", apiKey);
		multipart.add("timestamp", Long.toString(timestamp));
		multipart.add("signature", signature);
		if (StringUtils.hasText(folder)) {
			multipart.add("folder", folder);
		}
		Map<String, Object> response;
		try {
			response = restClient.post()
					.uri(CLOUDINARY_BASE_URL + cloudName + "/" + resourceType + "/upload")
					.contentType(MediaType.MULTIPART_FORM_DATA)
					.body(multipart)
					.retrieve()
					.body(new ParameterizedTypeReference<>() {
					});
		} catch (RestClientException exception) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "Không thể tải tệp lên Cloudinary");
		}
		if (response == null || response.get("secure_url") == null) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "Cloudinary không trả về đường dẫn tệp");
		}
		String url = response.get("secure_url").toString();
		Object publicId = response.get("public_id");
		return Map.of(
				"url", url,
				"fileName", publicId == null ? url : publicId.toString(),
				"contentType", contentType);
	}

	private Map<String, Object> storeLocally(MultipartFile file, String extension, String contentType) {
		String fileName = UUID.randomUUID() + extension;
		Path target = directory.resolve(fileName).normalize();
		if (!target.getParent().equals(directory)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Tên tệp không hợp lệ");
		}
		try {
			Files.createDirectories(directory);
			try (var input = file.getInputStream()) {
				Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException exception) {
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu tệp tải lên");
		}
		return Map.of("url", "/uploads/" + fileName, "fileName", fileName, "contentType", contentType);
	}

	static String cloudinarySignature(Map<String, String> params, String apiSecret) {
		Map<String, String> sorted = new TreeMap<>(params);
		StringBuilder payload = new StringBuilder();
		for (Map.Entry<String, String> entry : sorted.entrySet()) {
			if (!payload.isEmpty()) {
				payload.append('&');
			}
			payload.append(entry.getKey()).append('=').append(entry.getValue());
		}
		payload.append(apiSecret);
		try {
			byte[] digest = MessageDigest.getInstance("SHA-1")
					.digest(payload.toString().getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("Không thể tạo chữ ký Cloudinary", exception);
		}
	}

	public Path resolve(String fileName) {
		if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp");
		}
		Path file = directory.resolve(fileName).normalize();
		if (!file.getParent().equals(directory) || !Files.isRegularFile(file)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp");
		}
		return file;
	}

	private static final class NamedByteArrayResource extends ByteArrayResource {

		private final String filename;

		private NamedByteArrayResource(byte[] byteArray, String filename) {
			super(byteArray);
			this.filename = filename;
		}

		@Override
		public String getFilename() {
			return filename;
		}
	}
}
