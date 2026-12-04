package au.org.ala.spatial.portal

import grails.testing.services.ServiceUnitTest
import spock.lang.Specification

class SpeciesListCacheServiceSpec extends Specification implements ServiceUnitTest<SpeciesListCacheService> {

    HubWebService hubWebService = Mock(HubWebService)
    Map cachedQueries = [:]

    @Override
    Closure doWithConfig() {
        { config ->
            config.lists.url = 'https://lists.example.org'
            config.lists.areaReportSpeciesLists = []
        }
    }

    def setup() {
        service.hubWebService = hubWebService
        def cache = new Expando(
                get: { key -> cachedQueries.containsKey(key) ? new Expando(get: { cachedQueries[key] }) : null },
                put: { key, value -> cachedQueries[key] = value }
        )
        service.grailsCacheManager = new Expando(getCache: { name -> cache })
    }

    void "returns configured area report queries, i18n keys and selection defaults"() {
        given:
        config.lists.areaReportSpeciesLists = [
                [name: 'Local priorities', query: 'species_list_uid:dr123', defaultSelected: true],
                [name: 'Invasive Species', i18n: 370, query: 'species_list_uid:dr456']
        ]

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        0 * hubWebService._
        lists == [
                [name: 'Local priorities', query: 'species_list_uid:dr123', defaultSelected: true],
                [name: 'Invasive Species', query: 'species_list_uid:dr456', defaultSelected: false, i18n: 370]
        ]
    }

    void "resolves configured list URLs to cached biocache queries"() {
        given:
        config.lists.areaReportSpeciesLists = [
                [name: 'Regional priorities', url: '/ws/speciesList/?isPriority=eq:true', defaultSelected: false]
        ]

        when:
        def lists = service.getAreaReportSpeciesLists()
        def cachedLists = service.getAreaReportSpeciesLists()

        then:
        1 * hubWebService.getUrl('https://lists.example.org/ws/speciesList/?isPriority=eq:true', null, false) >>
                '{"lists":[{"dataResourceUid":"dr123"},{"id":"dr456"}]}'
        lists == [[name: 'Regional priorities', query: 'species_list_uid:(dr123 OR dr456)', defaultSelected: false]]
        cachedLists == lists
    }

    void "skips entries without a name or that resolve to no lists"() {
        given:
        config.lists.areaReportSpeciesLists = [
                [query: 'species_list_uid:dr1'],
                [name: 'Empty', url: '/empty'],
                [name: 'Broken', url: '/broken']
        ]

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        1 * hubWebService.getUrl('https://lists.example.org/empty', null, false) >> '{"lists":[]}'
        1 * hubWebService.getUrl('https://lists.example.org/broken', null, false) >> { throw new IOException('down') }
        lists == []
        cachedQueries.isEmpty()
    }

    void "does not call the lists service for relative URLs when lists.url is empty"() {
        given:
        config.lists.url = ''
        config.lists.areaReportSpeciesLists = [[name: 'Invasive Species', url: '/ws/speciesList/?isInvasive=eq:true']]

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        0 * hubWebService._
        lists == []
    }
}
