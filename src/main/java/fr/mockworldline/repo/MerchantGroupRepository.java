package fr.mockworldline.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import fr.mockworldline.domain.MerchantGroup;

public interface MerchantGroupRepository extends JpaRepository<MerchantGroup, String> {

    List<MerchantGroup> findAllByOrderByIdAsc();

    List<MerchantGroup> findByApiKeyId(String apiKeyId);

    List<MerchantGroup> findByWebhookKeyId(String webhookKeyId);
}
