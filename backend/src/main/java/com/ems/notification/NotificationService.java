package com.ems.notification;

import com.ems.common.PageResponse;
import com.ems.common.exception.ApiException;
import com.ems.notification.entity.Notification;
import com.ems.notification.repository.NotificationRepository;
import com.ems.security.CurrentUser;
import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class NotificationService {

    private final NotificationRepository repository;
    private final UserRepository userRepository;

    public NotificationService(NotificationRepository repository, UserRepository userRepository) {
        this.repository = repository;
        this.userRepository = userRepository;
    }

    public record NotificationResponse(Long id, String type, String title, String message, String resourceType,
                                       Long resourceId, Instant readAt, Instant createdAt) {
    }

    @Transactional
    public void notify(Long userId, String type, String title, String message, String resourceType, Long resourceId) {
        if (userId == null) {
            return;
        }
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setMessage(message);
        n.setResourceType(resourceType);
        n.setResourceId(resourceId);
        repository.save(n);
    }

    @Transactional
    public void notifyRole(String roleCode, String type, String title, String message, String resourceType, Long resourceId) {
        List<User> users = userRepository.findByRole_Code(roleCode);
        for (User user : users) {
            if (user.isEnabled()) {
                notify(user.getId(), type, title, message, resourceType, resourceId);
            }
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> listMine(int page, int size) {
        Long userId = CurrentUser.get().id();
        return PageResponse.of(repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size)), NotificationService::toDto);
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        return repository.countByUserIdAndReadAtIsNull(CurrentUser.get().id());
    }

    @Transactional
    public NotificationResponse markRead(Long id) {
        Notification notification = repository.findByIdAndUserId(id, CurrentUser.get().id())
                .orElseThrow(() -> ApiException.notFound("Notification introuvable"));
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
            repository.save(notification);
        }
        return toDto(notification);
    }

    @Transactional
    public int markAllRead() {
        return repository.markAllRead(CurrentUser.get().id(), Instant.now());
    }

    private static NotificationResponse toDto(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getResourceType(),
                n.getResourceId(), n.getReadAt(), n.getCreatedAt());
    }
}
