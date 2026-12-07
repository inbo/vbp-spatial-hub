import {beforeAll, beforeEach, describe, expect, it, vi} from 'vitest';

beforeAll(function () {
    loadScript('grails-app/assets/thirdparty/jquery-csv/jquery.csv.js');
    ['map-service', 'biocache-service', 'lists-service', 'layers-service'].forEach(function (name) {
        angular.module(name, []);
    });
    loadSpApp('controller/areaReportCtrl.js');
});

describe('Area report species list', function () {
    var scope, rootScope, biocache, layout, q;

    beforeEach(function () {
        $SH.areaReportSpeciesListColumns = {first: ['Vernacular Name'], exclude: ['Genus']};
        var injector = angular.injector(['ng', 'ngMock', 'area-report-ctrl']);
        rootScope = injector.get('$rootScope');
        q = injector.get('$q');
        scope = rootScope.$new();
        biocache = {
            newQuery: function () { return {bs: 'https://biocache.test', ws: 'https://hub.test'}; },
            registerQuery: function () { return q.defer().promise; },
            speciesList: vi.fn(),
            speciesListEndemic: vi.fn()
        };
        layout = {addToModeless: vi.fn(), openModal: vi.fn()};
        injector.get('$controller')('AreaReportCtrl', {
            $scope: scope,
            MapService: {},
            $timeout: vi.fn(),
            LayoutService: layout,
            $uibModalInstance: {},
            BiocacheService: biocache,
            data: {},
            $http: {},
            ListsService: {},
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
});
