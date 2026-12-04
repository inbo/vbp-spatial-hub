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

    /** Plain config, so entries are not merged with application.yml defaults or other tests. */
    private void useLists(Map areaReportSpeciesLists, String listsUrl = 'https://lists.example.org') {
        service.grailsApplication = new Expando(config: [lists: [url: listsUrl, areaReportSpeciesLists: areaReportSpeciesLists]])
    }

    void "returns configured area report queries and selection defaults, keyed by label"() {
        given:
        useLists([
                'Local priorities': [query: 'species_list_uid:dr123', defaultSelected: true],
                'Invasive Species': [query: 'species_list_uid:dr456']
        ])

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        0 * hubWebService._
        lists == [
                [name: 'Local priorities', query: 'species_list_uid:dr123', defaultSelected: true],
                [name: 'Invasive Species', query: 'species_list_uid:dr456', defaultSelected: false]
        ]
    }

    void "resolves configured list URLs to cached biocache queries"() {
        given:
        useLists([
                'Regional priorities': [url: '/ws/speciesList/?isPriority=eq:true', defaultSelected: false]
        ])

        when:
        def lists = service.getAreaReportSpeciesLists()
        def cachedLists = service.getAreaReportSpeciesLists()

        then:
        1 * hubWebService.getUrl('https://lists.example.org/ws/speciesList/?isPriority=eq:true', null, false) >>
                '{"lists":[{"dataResourceUid":"dr123"},{"id":"dr456"}]}'
        lists == [[name: 'Regional priorities', query: 'species_list_uid:(dr123 OR dr456)', defaultSelected: false]]
        cachedLists == lists
    }

    void "skips disabled entries, flattened config artifacts and lists that resolve to nothing"() {
        given:
        useLists([
                'Disabled'      : [query: 'species_list_uid:dr1', enabled: false],
                'Disabled.query': 'species_list_uid:dr1',
                'Listed[0]'     : [query: 'species_list_uid:dr2'],
                'Empty'         : [url: '/empty'],
                'Broken'        : [url: '/broken'],
                'From env'      : [query: 'species_list_uid:dr3', defaultSelected: 'true']
        ])

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        1 * hubWebService.getUrl('https://lists.example.org/empty', null, false) >> '{"lists":[]}'
        1 * hubWebService.getUrl('https://lists.example.org/broken', null, false) >> { throw new IOException('down') }
        lists == [[name: 'From env', query: 'species_list_uid:dr3', defaultSelected: true]]
        cachedQueries.isEmpty()
    }

    void "ignores the old list format"() {
        given:
        service.grailsApplication = new Expando(config: [lists: [areaReportSpeciesLists: [[name: 'Old style', query: 'species_list_uid:dr1']]]])

        expect:
        service.getAreaReportSpeciesLists() == []
    }

    void "does not call the lists service for relative URLs when lists.url is empty"() {
        given:
        useLists(['Invasive Species': [url: '/ws/speciesList/?isInvasive=eq:true']], '')

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        0 * hubWebService._
        lists == []
    }

    void "merges configured entries with the application.yml defaults by label"() {
        given: 'real Grails config, which already holds the Invasive/Threatened defaults'
        config.lists.areaReportSpeciesLists = [
                'Threatened Species': [enabled: false],
                'Soortenbesluit'    : [query: 'species_list_uid:dr391', defaultSelected: true]
        ]

        when:
        def lists = service.getAreaReportSpeciesLists()

        then:
        1 * hubWebService.getUrl('https://lists.example.org/ws/speciesList/?isInvasive=eq:true&isAuthoritative=eq:true', null, false) >>
                '{"lists":[{"dataResourceUid":"dr10"}]}'
        0 * hubWebService._
        lists == [
                [name: 'Invasive Species', query: 'species_list_uid:(dr10)', defaultSelected: true],
                [name: 'Soortenbesluit', query: 'species_list_uid:dr391', defaultSelected: true]
        ]
    }
}
