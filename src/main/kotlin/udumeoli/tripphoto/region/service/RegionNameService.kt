package udumeoli.tripphoto.region.service

import org.springframework.stereotype.Service
import udumeoli.tripphoto.region.RegionCodes
import udumeoli.tripphoto.region.entity.Region
import udumeoli.tripphoto.region.repository.RegionRepository
import java.util.Locale

/** Static migration data is read once, so a map request never issues one query per region. */
@Service
class RegionNameService(
    private val regionRepository: RegionRepository,
) {
    private val regionsByCode: Map<String, Region> by lazy {
        regionRepository.findAll().associateBy { it.regionCode }
    }

    fun all(
        locale: Locale,
        countryCode: String = RegionCodes.KOREA,
    ): List<RegionNamePayload> =
        catalog(locale) {
            it.countryCode == countryCode && it.recordable && it.regionLevel != "country"
        }

    fun countryCode(regionCode: String): String? = regionsByCode[regionCode]?.countryCode

    /** 한국의 기존 도 집계 코드는 유지하고, 해외는 명시적으로 등록된 상위 행정구역만 사용한다. */
    fun provinceCode(regionCode: String): String? {
        val region = regionsByCode[regionCode] ?: return null
        return if (region.countryCode == RegionCodes.KOREA) {
            regionCode.take(2)
        } else {
            val visited = mutableSetOf<String>()
            generateSequence(region) { it.parentRegionCode?.let(regionsByCode::get) }
                .takeWhile { visited.add(it.regionCode) }
                .firstOrNull { it.regionLevel == "province" }
                ?.regionCode
        }
    }

    private fun catalog(
        locale: Locale,
        include: (Region) -> Boolean,
    ): List<RegionNamePayload> =
        regionsByCode.values
            .filter(include)
            .sortedBy { it.regionCode }
            .map { region ->
                RegionNamePayload(
                    regionCode = region.regionCode,
                    name = localizedName(region, locale),
                    nameKo = region.regionName,
                    nameEn = region.nameEng ?: region.regionName,
                    countryCode = region.countryCode,
                    parentRegionCode = region.parentRegionCode,
                    level = region.regionLevel,
                    recordable = region.recordable,
                )
            }

    fun name(
        regionCode: String,
        locale: Locale,
    ): String = regionsByCode[regionCode]?.let { localizedName(it, locale) } ?: regionCode

    private fun localizedName(
        region: Region,
        locale: Locale,
    ): String =
        if (locale.language == Locale.ENGLISH.language) {
            region.nameEng ?: region.regionName
        } else {
            region.regionName
        }
}

data class RegionNamePayload(
    val regionCode: String,
    val name: String,
    val nameKo: String,
    val nameEn: String,
    val countryCode: String,
    val parentRegionCode: String?,
    val level: String,
    val recordable: Boolean,
)
