package com.housingplatform.property;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.property.service.impl.PropertyServiceImpl;
import com.housingplatform.property.service.impl.PropertyTourServiceImpl;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;

/**
 * A company's property list and search results are cached. Every operation that changes a property
 * has to clear them, or an edited price keeps showing the old figure in the list while the property
 * page and the order use the new one.
 */
class PropertyListCacheEvictionTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "createProperty",
                "updateProperty",
                "deleteProperty",
                "uploadPropertyMedia",
                "deletePropertyImage"
            })
    void everyChangeToAPropertyClearsTheCachedLists(String methodName) {
        assertClearsCachedLists(PropertyServiceImpl.class, methodName);
    }

    /** A tour change flips hasVirtualTour on the cached property and on the cached lists. */
    @ParameterizedTest
    @ValueSource(strings = {"addScene", "updateScene", "deleteScene", "setExternalUrl"})
    void everyChangeToATourClearsTheCachedPropertyAndLists(String methodName) {
        assertClearsCachedLists(PropertyTourServiceImpl.class, methodName);
        Method method =
                Arrays.stream(PropertyTourServiceImpl.class.getDeclaredMethods())
                        .filter(m -> m.getName().equals(methodName))
                        .findFirst()
                        .orElseThrow();
        assertThat(Arrays.stream(method.getAnnotation(Caching.class).evict()))
                .anyMatch(e -> Arrays.asList(e.value()).contains("properties"));
    }

    private static void assertClearsCachedLists(Class<?> type, String methodName) {
        Method method =
                Arrays.stream(type.getDeclaredMethods())
                        .filter(m -> m.getName().equals(methodName))
                        .findFirst()
                        .orElseThrow();
        Caching caching = method.getAnnotation(Caching.class);
        Stream<CacheEvict> evictions =
                caching != null
                        ? Arrays.stream(caching.evict())
                        : Stream.ofNullable(method.getAnnotation(CacheEvict.class));
        List<String> clearedCompletely =
                evictions
                        .filter(CacheEvict::allEntries)
                        .flatMap(e -> Arrays.stream(e.value()))
                        .toList();
        assertThat(clearedCompletely).contains("availablePropertiesByOrg", "propertiesSearch");
    }
}
