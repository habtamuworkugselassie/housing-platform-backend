package com.housingplatform.admin.api;

import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.admin.service.ContentTranslationService;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;

/**
 * Sees every entity that is created or edited and hands the text of its switched-on fields to the
 * translation ({@code Property.title}, {@code Building.description}: whatever an admin switched
 * on). No entity and no field is named here; the names come from the entity being saved.
 *
 * <p>Only the text is taken, never the entity, and nothing is read or written here: the queueing
 * happens afterwards, on another thread.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ContentTranslationEntityListener
        implements PostInsertEventListener, PostUpdateEventListener {

    private final EntityManagerFactory entityManagerFactory;
    private final ContentTranslationConfig config;
    private final ContentTranslationService translations;

    @PostConstruct
    void register() {
        EventListenerRegistry registry =
                entityManagerFactory
                        .unwrap(SessionFactoryImplementor.class)
                        .getServiceRegistry()
                        .getService(EventListenerRegistry.class);
        registry.appendListeners(EventType.POST_INSERT, this);
        registry.appendListeners(EventType.POST_UPDATE, this);
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        saved(event.getPersister(), event.getState());
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        saved(event.getPersister(), event.getState());
    }

    private void saved(EntityPersister persister, Object[] state) {
        try {
            if (state == null || !config.translateOnSave()) return;
            String entity = entityName(persister);
            String[] names = persister.getPropertyNames();
            List<String> texts = new ArrayList<>();
            for (int i = 0; i < names.length && i < state.length; i++) {
                Object value = state[i];
                if (value == null || !config.fieldEnabled(entity, names[i])) continue;
                if (value instanceof String text) {
                    texts.add(text);
                } else if (value instanceof Collection<?> many) {
                    for (Object item : many) if (item instanceof String text) texts.add(text);
                }
            }
            if (!texts.isEmpty()) translations.textsSaved(texts);
        } catch (RuntimeException e) {
            // A save must never fail because of its translation.
            log.debug("Could not note saved text for translation: {}", e.getMessage());
        }
    }

    /** The entity's name as the settings list it: {@code Property}, not its full class name. */
    private static String entityName(EntityPersister persister) {
        String name = persister.getEntityName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }
}
