package udumeoli.tripphoto.region.graphql

import graphql.schema.DataFetchingEnvironment
import org.springframework.graphql.data.method.annotation.Argument
import org.springframework.graphql.data.method.annotation.QueryMapping
import org.springframework.graphql.data.method.annotation.SchemaMapping
import org.springframework.stereotype.Controller
import udumeoli.tripphoto.auth.annotation.LoginUser
import udumeoli.tripphoto.region.service.RegionNamePayload
import udumeoli.tripphoto.region.service.RegionNameService
import udumeoli.tripphoto.trip.dto.MapCellPayload
import udumeoli.tripphoto.trip.dto.TripPayload
import udumeoli.tripphoto.trip.dto.VisitedCountryPayload
import udumeoli.tripphoto.trip.dto.VisitedRegionPayload
import udumeoli.tripphoto.user.service.UserService

@Controller
class RegionNameGraphQlController(
    private val regionNameService: RegionNameService,
    private val userService: UserService,
) {
    @QueryMapping
    fun regions(
        @LoginUser currentUserId: Long,
        @Argument countryCode: String?,
        environment: DataFetchingEnvironment,
    ): List<RegionNamePayload> =
        regionNameService.all(
            environment.locale,
            countryCode ?: userService.getCurrentUser(currentUserId).defaultCountryCode,
        )

    @SchemaMapping(typeName = "Trip", field = "regionName")
    fun tripRegionName(
        trip: TripPayload,
        environment: DataFetchingEnvironment,
    ): String = regionNameService.name(trip.regionCode, environment.locale)

    @SchemaMapping(typeName = "VisitedRegion", field = "regionName")
    fun visitedRegionName(
        region: VisitedRegionPayload,
        environment: DataFetchingEnvironment,
    ): String = regionNameService.name(region.regionCode, environment.locale)

    @SchemaMapping(typeName = "VisitedCountry", field = "countryName")
    fun visitedCountryName(
        country: VisitedCountryPayload,
        environment: DataFetchingEnvironment,
    ): String = regionNameService.name(country.countryCode, environment.locale)

    @SchemaMapping(typeName = "MapCell", field = "regionName")
    fun mapCellRegionName(
        cell: MapCellPayload,
        environment: DataFetchingEnvironment,
    ): String = regionNameService.name(cell.regionCode, environment.locale)
}
