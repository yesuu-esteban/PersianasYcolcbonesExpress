package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.IntegranteChat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IntegranteChatRepository extends JpaRepository<IntegranteChat, Long> {

    Optional<IntegranteChat> findByUsernameIgnoreCase(String username);

    List<IntegranteChat> findAllByOrderByUsernameAsc();
}