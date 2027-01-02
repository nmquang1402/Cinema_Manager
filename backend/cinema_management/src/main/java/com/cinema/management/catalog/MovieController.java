package com.cinema.management.catalog;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.catalog.favorite.FavoriteService;
import com.cinema.management.catalog.manage.MovieManagementService;
import com.cinema.management.common.CinemaDtos.MovieRequest;
import com.cinema.management.user.AppUser;

import jakarta.validation.Valid;

@RestController
public class MovieController {

	private final MovieCatalogService movieCatalogService;
	private final MovieManagementService movieManagementService;
	private final FavoriteService favoriteService;

	public MovieController(
			MovieCatalogService movieCatalogService,
			MovieManagementService movieManagementService,
			FavoriteService favoriteService) {
		this.movieCatalogService = movieCatalogService;
		this.movieManagementService = movieManagementService;
		this.favoriteService = favoriteService;
	}

	@GetMapping("/api/customer/movies")
	public List<Map<String, Object>> browse(
			@RequestParam(required = false) String query,
			@RequestParam(required = false) String status) {
		return movieCatalogService.browse(query, status);
	}

	@GetMapping("/api/customer/movies/{movieId}")
	public Map<String, Object> movie(@PathVariable long movieId) {
		return movieCatalogService.getMovie(movieId);
	}

	@GetMapping("/api/customer/movies/favorites")
	public List<Map<String, Object>> favorites(@AuthenticationPrincipal AppUser user) {
		return favoriteService.favorites(user.getId());
	}

	@PostMapping("/api/customer/movies/{movieId}/favorite")
	public ResponseEntity<Void> addFavorite(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long movieId) {
		favoriteService.addFavorite(user.getId(), movieId);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/api/customer/movies/{movieId}/favorite")
	public ResponseEntity<Void> removeFavorite(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long movieId) {
		favoriteService.removeFavorite(user.getId(), movieId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/api/admin/movies")
	public List<Map<String, Object>> adminBrowse(@RequestParam(required = false) String query) {
		return movieCatalogService.browseAll(query);
	}

	@PostMapping("/api/admin/movies")
	public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody MovieRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(movieManagementService.create(request));
	}

	@PutMapping("/api/admin/movies/{movieId}")
	public Map<String, Object> update(
			@PathVariable long movieId,
			@Valid @RequestBody MovieRequest request) {
		return movieManagementService.update(movieId, request);
	}

	@DeleteMapping("/api/admin/movies/{movieId}")
	public ResponseEntity<Void> delete(@PathVariable long movieId) {
		movieManagementService.delete(movieId);
		return ResponseEntity.noContent().build();
	}
}
