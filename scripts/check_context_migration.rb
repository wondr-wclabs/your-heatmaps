#!/usr/bin/env ruby
# Desktop SQLite check of Room's generated v5 -> v6 SQL. Does not open personal app data.
require 'json'
require 'open3'
root=File.expand_path('..', __dir__)
schema=JSON.parse(File.read(File.join(root,'app/schemas/com.example.yourheatmaps.data.db.HeatmapDatabase/5.json')))
migration=File.read(File.join(root,'app/build/generated/ksp/debug/kotlin/com/example/yourheatmaps/data/db/HeatmapDatabase_AutoMigration_5_6_Impl.kt'))
sql=schema.fetch('database').fetch('entities').flat_map { |entity|
  ([entity.fetch('createSql')]+entity.fetch('indices',[]).map { |index| index.fetch('createSql') })
    .map { |query| query.gsub('${TABLE_NAME}',entity.fetch('tableName'))+';' }
}
sql << "INSERT INTO named_places VALUES (1,'Original Gym',6.5,3.4,50);"
sql << "INSERT INTO place_stays (id,placeId,placeName,latitude,longitude,radiusMeters,startedAt,endedAt,sessionStartedAtMs,isOpen) VALUES (1,1,'Original Gym',6.5,3.4,50,1000,11000,1000,0);"
queries=migration.scan(/connection\.execSQL\("([^"\n]+)"\)/).flatten
abort('No generated migration SQL found') if queries.empty?
sql.concat(queries.map { |query| query+';' })
sql << "CREATE TEMP TABLE verification (ok INTEGER CHECK(ok=1));"
sql << "INSERT INTO verification SELECT COUNT(*)=1 FROM named_places WHERE name='Original Gym' AND placeType='place' AND useMappedBuilding=1;"
sql << "INSERT INTO verification SELECT COUNT(*)=1 FROM place_stays WHERE placeName='Original Gym' AND endedAt-startedAt=10000 AND source='saved' AND contextPath='' AND isVenue=1 AND boundaryJson IS NULL;"
sql << "INSERT INTO verification SELECT COUNT(*)=3 FROM sqlite_master WHERE type='table' AND name IN ('map_places','place_coverage','journey_legs');"
sql << "SELECT 'PASS: v5 snapshots retained, v6 defaults valid, 3 context tables created';"
output,error,status=Open3.capture3('sqlite3', ':memory:', stdin_data: ".bail on\n"+sql.join("\n"))
puts output
warn error unless error.empty?
exit(status.success? ? 0 : 1)
