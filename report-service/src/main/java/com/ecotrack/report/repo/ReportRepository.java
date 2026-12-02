package com.ecotrack.report.repo;

import com.ecotrack.report.domain.Report;
import com.ecotrack.report.domain.ReportStatus;
import com.ecotrack.report.domain.TransmissionStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> {

    @Query("""
        SELECT r
        FROM Report r
        WHERE r.status = :status
          AND r.transmissionStatus = :transmissionStatus
          AND r.collectionId IS NOT NULL
          AND TRIM(r.collectionId) <> ''
        ORDER BY r.updatedAt ASC
        """)
    List<Report> findPendingTransmission(
            @Param("status") ReportStatus status,
            @Param("transmissionStatus") TransmissionStatus transmissionStatus
    );
}