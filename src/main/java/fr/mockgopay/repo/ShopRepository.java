package fr.mockgopay.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import fr.mockgopay.domain.Shop;

public interface ShopRepository extends JpaRepository<Shop, Long> {

    List<Shop> findAllByOrderByNameAscGoidAsc();

    List<Shop> findByClientId(String clientId);
}
