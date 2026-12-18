package fr.mockworldline.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import fr.mockworldline.domain.Merchant;

public interface MerchantRepository extends JpaRepository<Merchant, String> {

    List<Merchant> findAllByOrderByPspidAsc();

    List<Merchant> findByGroupId(String groupId);

    List<Merchant> findByApiKeyId(String apiKeyId);

    List<Merchant> findByWebhookKeyId(String webhookKeyId);
}
