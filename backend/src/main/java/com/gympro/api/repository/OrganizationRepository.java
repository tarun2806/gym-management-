package com.gympro.api.repository;

import com.gympro.api.model.Organization;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrganizationRepository extends JpaRepository<Organization, String> {
    List<Organization> findByOwnerId(String ownerId);

    Optional<Organization> findBySlug(String slug);

    /**
     * Pessimistic row lock on the organization — serializes last-owner
     * checks so two concurrent owner-removal requests cannot both pass.
     * Must be called inside a transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Organization o where o.id = :id")
    Optional<Organization> findByIdForUpdate(@Param("id") String id);
}
