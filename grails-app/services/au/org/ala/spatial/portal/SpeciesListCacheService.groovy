package au.org.ala.spatial.portal

import grails.converters.JSON

/**
 * Resolves the species lists shown in the area report (config: lists.areaReportSpeciesLists)
 * into biocache queries, caching any lookups against the species lists service.
 */
class SpeciesListCacheService {
    static final String CACHE_NAME = 'areaReportSpeciesListsCache'

    def grailsApplication
    def hubWebService
    def grailsCacheManager

    /**
     * @return one entry per usable configured list: [name, i18n (optional), query, defaultSelected].
     * Entries without a name, or whose query cannot be resolved, are left out.
     */
    List<Map> getAreaReportSpeciesLists() {
        def lists = []
        (grailsApplication.config.lists.areaReportSpeciesLists ?: []).each { list ->
            def query = list.query ?: (list.url ? getSpeciesListQuery(list.url as String) : '')

            if (!list.name) {
                log.warn("Ignoring lists.areaReportSpeciesLists entry without a name: ${list}")
            } else if (query) {
                def entry = [name: list.name, query: query, defaultSelected: list.defaultSelected == true]
                if (list.i18n) {
                    entry.i18n = list.i18n
                }
                lists << entry
            }
        }
        return lists
    }

    /**
     * Turns a species lists service search (e.g. /ws/speciesList/?isInvasive=eq:true) into a
     * biocache query matching every list it returns. Returns '' when nothing could be resolved.
     */
    private String getSpeciesListQuery(String path) {
        def cache = grailsCacheManager.getCache(CACHE_NAME)
        def cachedQuery = cache.get(path)?.get()
        if (cachedQuery != null) {
            return cachedQuery
        }

        def url = path
        if (!path.startsWith('http')) {
            if (!grailsApplication.config.lists.url) {
                log.warn("No lists.url configured, cannot resolve area report species list ${path}.")
                return ''
            }
            url = "${grailsApplication.config.lists.url}${path}"
        }

        log.info("Refreshing ${CACHE_NAME} for ${url}")
        try {
            def response = JSON.parse(hubWebService.getUrl(url, null, false)) as Map
            def listIds = response.lists.collect { it.dataResourceUid ?: it.id }.findAll { it }
            def query = listIds ? "species_list_uid:(${listIds.join(' OR ')})" : ''
            if (query) {
                cache.put(path, query)
            }
            return query
        } catch (err) {
            log.error("Failed to resolve area report species list ${url}. It will be retried on the next request; " +
                    "successful lookups are cached for 15 minutes (see resetCaches).", err)
            return ''
        }
    }
}
