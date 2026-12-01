package com.cinema.management.media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cinema.management.common.ApiException;

@Service
public class MediaStorageService {

	private static final long IMAGE_MAX_SIZE = 10L * 1024 * 1024;
	private static final long VIDEO_MAX_SIZE = 100L * 1024 * 1024;
	private static final Map<String, String> EXTENSIONS = Map.of(
			"image/jpeg", ".jpg",
			"image/png", ".png",
			"image/webp", ".webp",
			"video/mp4", ".mp4",
			"video/webm", ".webm");

	private final Path directory;

	public MediaStorageService(@Value("${app.media.directory:uploads}") String directory) {
		this.directory = Path.of(directory).toAbsolutePath().normalize();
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
}
