package com.ecotrack.report.service;

import com.ecotrack.report.domain.Report;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.*;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class PhotoStorageService {

    private static final long MAX_SIZE = 5L * 1024L * 1024L;

    private final Path directory;

    public PhotoStorageService(
            @Value("${PHOTO_DIR:./data/photos}") String directory) {
        this.directory = Paths.get(directory).toAbsolutePath().normalize();
    }

    public void store(UUID reportId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A photo file is required"
            );
        }

        if (file.getSize() > MAX_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Photo must not exceed 5 MB"
            );
        }

        String extension = extensionFor(file.getContentType());

        try {
            Files.createDirectories(directory);

            Path temporary = directory.resolve(
                    reportId + "-" + UUID.randomUUID() + ".tmp"
            );

            Path destination = directory.resolve(reportId + "." + extension);

            Files.copy(file.getInputStream(), temporary);

            Files.move(
                    temporary,
                    destination,
                    StandardCopyOption.REPLACE_EXISTING
            );

            deleteOldVersions(reportId, destination);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to store the uploaded photo",
                    exception
            );
        }
    }

    public StoredPhoto load(UUID reportId) {
        try {
            if (!Files.exists(directory)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Photo not found"
                );
            }

            Optional<Path> photo;

            try (Stream<Path> files = Files.list(directory)) {
                photo = files
                        .filter(path -> path.getFileName().toString()
                                .startsWith(reportId + "."))
                        .filter(Files::isRegularFile)
                        .findFirst();
            }

            Path path = photo.orElseThrow(() ->
                    new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Photo not found"
                    )
            );

            String name = path.getFileName().toString().toLowerCase();

            String contentType;
            if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
                contentType = "image/jpeg";
            } else if (name.endsWith(".png")) {
                contentType = "image/png";
            } else if (name.endsWith(".webp")) {
                contentType = "image/webp";
            } else {
                throw new ResponseStatusException(
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                        "Unsupported stored photo format"
                );
            }

            return new StoredPhoto(path, contentType);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read the photo",
                    exception
            );
        }
    }

    private String extensionFor(String contentType) {
        if ("image/jpeg".equalsIgnoreCase(contentType)) {
            return "jpg";
        }
        if ("image/png".equalsIgnoreCase(contentType)) {
            return "png";
        }
        if ("image/webp".equalsIgnoreCase(contentType)) {
            return "webp";
        }

        throw new ResponseStatusException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Only JPEG, PNG and WEBP images are accepted"
        );
    }

    private void deleteOldVersions(UUID reportId, Path current) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            files.filter(path -> path.getFileName().toString()
                            .startsWith(reportId + "."))
                    .filter(path -> !path.equals(current))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                            // The current photo remains available.
                        }
                    });
        }
    }

    /** HTTP response serving the photo of a report (404 when it has none). Callers check who may see the report. */
    public ResponseEntity<Resource> download(Report report) {
        if (report.getPhotoUrl() == null || report.getPhotoUrl().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "This report has no photo"
            );
        }

        StoredPhoto photo = load(report.getId());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + report.getId() + "\""
                )
                .body(new FileSystemResource(photo.path()));
    }

    public record StoredPhoto(Path path, String contentType) {}
}