package com.cinema.management.media;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.cinema.management.common.ApiException;

import org.springframework.http.HttpStatus;

@RestController
public class MediaController {

	private final MediaStorageService mediaStorageService;

	public MediaController(MediaStorageService mediaStorageService) {
		this.mediaStorageService = mediaStorageService;
	}

	@PostMapping("/api/admin/media")
	public ResponseEntity<Map<String, Object>> upload(@RequestParam("file") MultipartFile file) {
		return ResponseEntity.status(HttpStatus.CREATED).body(mediaStorageService.store(file));
	}

	@GetMapping("/uploads/{fileName:.+}")
	public ResponseEntity<Resource> download(@org.springframework.web.bind.annotation.PathVariable String fileName) {
		Path path = mediaStorageService.resolve(fileName);
		try {
			String contentType = java.nio.file.Files.probeContentType(path);
			MediaType mediaType = contentType == null
					? MediaType.APPLICATION_OCTET_STREAM
					: MediaType.parseMediaType(contentType);
			return ResponseEntity.ok()
					.contentType(mediaType)
					.cacheControl(CacheControl.noCache())
					.header("X-Content-Type-Options", "nosniff")
					.body(new FileSystemResource(path));
		} catch (IOException exception) {
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc tệp tải lên");
		}
	}
}
