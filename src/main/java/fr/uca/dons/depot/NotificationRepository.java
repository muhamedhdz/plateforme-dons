package fr.uca.dons.depot;

import fr.uca.dons.domaine.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
}
