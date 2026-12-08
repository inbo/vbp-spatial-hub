import {beforeAll, beforeEach, describe, expect, it, vi} from 'vitest';

beforeAll(function () {
    loadScript('grails-app/assets/thirdparty/jquery-csv/jquery.csv.js');
    ['map-service', 'biocache-service', 'lists-service', 'layers-service'].forEach(function (name) {
        angular.module(name, []);
    });
    loadSpApp('controller/areaReportCtrl.js');
});

describe('Area report species list', function () {
    var scope, rootScope, biocache, layout, q, queryRegistration, timeout;

    beforeEach(function () {
        $SH.areaReportSpeciesListColumns = {first: ['Vernacular Name'], exclude: ['Genus']};
        $SH.areaReportHiddenItems = [];
        var injector = angular.injector(['ng', 'ngMock', 'area-report-ctrl']);
        rootScope = injector.get('$rootScope');
        q = injector.get('$q');
        queryRegistration = q.defer();
        timeout = vi.fn();
        scope = rootScope.$new();
        biocache = {
            newQuery: function () { return {bs: 'https://biocache.test', ws: 'https://hub.test'}; },
            registerQuery: function () { return queryRegistration.promise; },
            count: function () { return q.defer().promise; },
            speciesCount: function () { return q.defer().promise; },
            speciesList: vi.fn(),
            speciesListEndemic: vi.fn()
        };
        layout = {addToModeless: vi.fn(), openModal: vi.fn()};
        injector.get('$controller')('AreaReportCtrl', {
            $scope: scope,
            MapService: {},
            $timeout: timeout,
            LayoutService: layout,
            $uibModalInstance: {},
            BiocacheService: biocache,
            data: {area_km: 1},
            $http: {},
            ListsService: {urlUi: function () { return ''; }},
            LayersService: {},
            EventService: {}
        });
    });

    it.each([false, true])('orders and removes species columns in the preview and download (endemic: %s)', function (endemic) {
        var csv = '"names_and_lsid","Species Name","Genus","Vernacular Name","Conservation"\n' +
            '"id","Turdus merula","Turdus","Blackbird, ""common"" and ""black""","Other list"\n' +
            '"id2","Turdus iliacus","Turdus","",""\n';
        var method = endemic ? biocache.speciesListEndemic : biocache.speciesList;
        method.mockReturnValue(q.when(csv));
        var item = {name: 'Species', query: {}, extraQ: []};
        if (endemic) item.endemic = true;

        scope.list(item);
        rootScope.$digest();

        var modal = layout.openModal.mock.calls[0][1];
        expect($.csv.toArrays(modal.csv)).toEqual([
            ['names_and_lsid', 'Vernacular Name', 'Species Name', 'Conservation'],
            ['id', 'Blackbird, "common" and "black"', 'Turdus merula', 'Other list'],
            ['id2', '', 'Turdus iliacus', '']
        ]);
    });

    it('does not drop other columns when the vernacular column is absent', function () {
        biocache.speciesList.mockReturnValue(q.when('"names_and_lsid","Species Name","Genus"\n"id","Turdus merula","Turdus"\n'));

        scope.list({name: 'Species', query: {}});
        rootScope.$digest();

        expect($.csv.toArrays(layout.openModal.mock.calls[0][1].csv)).toEqual([
            ['names_and_lsid', 'Species Name'],
            ['id', 'Turdus merula']
        ]);
    });

    it('preserves the original CSV when no column configuration is provided', function () {
        delete $SH.areaReportSpeciesListColumns;
        var csv = '"names_and_lsid","Species Name","Genus","Vernacular Name"\n"id","Turdus merula","Turdus","Blackbird"\n';
        biocache.speciesList.mockReturnValue(q.when(csv));

        scope.list({name: 'Species', query: {}});
        rootScope.$digest();

        expect(layout.openModal.mock.calls[0][1].csv).toBe(csv);
    });

    it('passes configured species list links to report rows', function () {
        $SH.areaReportSpeciesLists = [
            {name: 'Soortenbesluit', query: 'species_list_uid:dr391', defaultSelected: true, link: '/lists/list/123'},
            {name: 'Invasive Species', query: 'species_list_uid:dr456', defaultSelected: true}
        ];
        scope.makeCSV = vi.fn();

        queryRegistration.resolve({qid: 'qid:1'});
        rootScope.$digest();

        expect(scope.items.find(function (item) { return item.name === 'Soortenbesluit'; }).nameLink).toBe('/lists/list/123');
        expect(scope.items.find(function (item) { return item.name === 'Invasive Species'; }).nameLink).toBeUndefined();
    });

    it.each([
        [[], ['Expert distributions', 'Checklist areas', 'Checklist species distributions'], true, true],
        [['expertDistributions', 'checklistAreas', 'checklistSpeciesDistributions'], [], false, false],
        [['checklistAreas'], ['Expert distributions', 'Checklist species distributions'], true, true]
    ])('controls report rows and their data requests for %j', function (hidden, visible, needsChecklists, needsDistributions) {
        Array.prototype.push.apply($SH.areaReportHiddenItems, hidden);
        scope.makeCSV = vi.fn();
        scope.checklistCounts = vi.fn(function () { return q.when(true); });
        scope.distributionCounts = vi.fn(function () { return q.when(true); });
        scope.journalMapDocumentCount = vi.fn(function () { return q.when(true); });
        scope.gazPointCounts = vi.fn(function () { return q.when(true); });

        queryRegistration.resolve({qid: 'qid:1'});
        rootScope.$digest();

        var names = scope.items.map(function (item) { return item.name; });
        ['Expert distributions', 'Checklist areas', 'Checklist species distributions'].forEach(function (name) {
            expect(names.includes(name)).toBe(visible.includes(name));
        });
        expect(names).toContain('Number of species');

        timeout.mock.calls[1][0]();
        rootScope.$digest();
        expect(scope.checklistCounts).toHaveBeenCalledTimes(needsChecklists ? 1 : 0);
        expect(scope.distributionCounts).toHaveBeenCalledTimes(needsDistributions ? 1 : 0);
        expect(scope.journalMapDocumentCount).toHaveBeenCalledOnce();
        expect(scope.gazPointCounts).toHaveBeenCalledOnce();
    });
});
