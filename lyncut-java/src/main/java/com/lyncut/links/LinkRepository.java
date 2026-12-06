package com.lyncut.links;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface LinkRepository extends JpaRepository<Link, String> {

    /** Only the columns the redirect needs. */
    interface RedirectView {
        String getTargetUrl();

        boolean isActive();
    }

    Optional<RedirectView> findRedirectByShortCode(String shortCode);

    Optional<Link> findByUserIdAndShortCode(String userId, String shortCode);

    @Query("""
            select l from Link l
            where l.userId = :userId
            order by l.createdAt desc, l.id desc
            """)
    List<Link> firstPage(@Param("userId") String userId, Pageable page);

    @Query("""
            select l from Link l
            where l.userId = :userId
              and (l.createdAt < :createdAt or (l.createdAt = :createdAt and l.id < :id))
            order by l.createdAt desc, l.id desc
            """)
    List<Link> pageAfter(@Param("userId") String userId,
                         @Param("createdAt") Instant createdAt,
                         @Param("id") String id,
                         Pageable page);

    // Each of these is one atomic statement scoped to (userId, shortCode); 0 rows means
    // "not yours or not there", which the service reports as 404 either way.

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update Link l set l.targetUrl = :targetUrl, l.updatedAt = :now "
            + "where l.userId = :userId and l.shortCode = :shortCode")
    int updateTargetUrl(@Param("userId") String userId, @Param("shortCode") String shortCode,
                        @Param("targetUrl") String targetUrl, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update Link l set l.active = :active, l.updatedAt = :now "
            + "where l.userId = :userId and l.shortCode = :shortCode")
    int updateActive(@Param("userId") String userId, @Param("shortCode") String shortCode,
                     @Param("active") boolean active, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("delete from Link l where l.userId = :userId and l.shortCode = :shortCode")
    int deleteOwned(@Param("userId") String userId, @Param("shortCode") String shortCode);
}
