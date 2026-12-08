# Погодные значки приборного экрана

Каталог содержит 44 погодных условия и 37 оригинальных рисунков приборного
экрана. Соответствия трёх источников прогноза условиям, публикуемым виджетом,
приведены в [основном README](../../README.md). Для 22 публикуемых китайских условий
рядом показаны значки нашего виджета: сначала день, затем ночь. Один рисунок
означает одинаковый значок в обоих случаях. Прочерк означает, что виджет
не публикует это китайское условие. Для Яндекса выбор по полю `icon` описан
в основной таблице; здесь показан выбор по внутреннему условию.
Общие «осадки» Гидрометцентра преобразуются в `RAIN`, передаются как `雨`
и используют значок дождя.

PNG сохранены без изменений, с исходными именами и прозрачностью. SVG рядом
с ними показывают эти же изображения на тёмной подложке, чтобы были видны
белые снежинки и другие светлые детали. Нажатие на превью открывает исходный PNG.
Контрольные суммы изображений приведены в [manifest.json](manifest.json).

| Приборный экран | Наш виджет: день / ночь | Тип | PNG приборного экрана |
| --- | --- | --- | --- |
| [<img src="ic_weather_clear.svg" width="64" height="64" alt="晴">](ic_weather_clear.png)<br>`晴` | [<img src="../widget-weather/yandex_dark_skc_d.svg" width="48" height="48" alt="skc_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_skc_d.png) [<img src="../widget-weather/yandex_dark_skc_n.svg" width="48" height="48" alt="skc_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_skc_n.png)<br>`skc_d` / `skc_n` | `CLEAR` | `ic_weather_clear.png` |
| [<img src="ic_weather_cloudy.svg" width="64" height="64" alt="大部晴朗">](ic_weather_cloudy.png)<br>`大部晴朗` | — | — | `ic_weather_cloudy.png` |
| [<img src="ic_weather_cloudy.svg" width="64" height="64" alt="多云">](ic_weather_cloudy.png)<br>`多云` | [<img src="../widget-weather/yandex_dark_bkn_d.svg" width="48" height="48" alt="bkn_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_bkn_d.png) [<img src="../widget-weather/yandex_dark_bkn_n.svg" width="48" height="48" alt="bkn_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_bkn_n.png)<br>`bkn_d` / `bkn_n` | `CLOUDY` | `ic_weather_cloudy.png` |
| [<img src="ic_weather_partlycloudy.svg" width="64" height="64" alt="少云">](ic_weather_partlycloudy.png)<br>`少云` | [<img src="../widget-weather/yandex_dark_bkn_d.svg" width="48" height="48" alt="bkn_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_bkn_d.png) [<img src="../widget-weather/yandex_dark_bkn_n.svg" width="48" height="48" alt="bkn_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_bkn_n.png)<br>`bkn_d` / `bkn_n` | `PARTLY_CLOUDY` | `ic_weather_partlycloudy.png` |
| [<img src="ic_weather_Yin.svg" width="64" height="64" alt="阴">](ic_weather_Yin.png)<br>`阴` | [<img src="../widget-weather/yandex_dark_ovc.svg" width="48" height="48" alt="ovc">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc.png)<br>`ovc`<br>День и ночь | `OVERCAST` | `ic_weather_Yin.png` |
| [<img src="ic_weather_shower.svg" width="64" height="64" alt="阵雨">](ic_weather_shower.png)<br>`阵雨` | — | — | `ic_weather_shower.png` |
| [<img src="ic_weather_localizedshower.svg" width="64" height="64" alt="局部阵雨">](ic_weather_localizedshower.png)<br>`局部阵雨` | — | — | `ic_weather_localizedshower.png` |
| [<img src="ic_weather_scour.svg" width="64" height="64" alt="小阵雨">](ic_weather_scour.png)<br>`小阵雨` | — | — | `ic_weather_scour.png` |
| [<img src="ic_weather_heavyshower.svg" width="64" height="64" alt="强阵雨">](ic_weather_heavyshower.png)<br>`强阵雨` | — | — | `ic_weather_heavyshower.png` |
| [<img src="ic_weather_snowshower.svg" width="64" height="64" alt="阵雪">](ic_weather_snowshower.png)<br>`阵雪` | — | — | `ic_weather_snowshower.png` |
| [<img src="ic_weather_lightsnowshower.svg" width="64" height="64" alt="小阵雪">](ic_weather_lightsnowshower.png)<br>`小阵雪` | — | — | `ic_weather_lightsnowshower.png` |
| [<img src="ic_weather_fog.svg" width="64" height="64" alt="雾">](ic_weather_fog.png)<br>`雾` | [<img src="../widget-weather/yandex_dark_fg_d.svg" width="48" height="48" alt="fg_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_d.png) [<img src="../widget-weather/yandex_dark_fg_n.svg" width="48" height="48" alt="fg_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_n.png)<br>`fg_d` / `fg_n` | `FOG` | `ic_weather_fog.png` |
| [<img src="ic_weather_frostfog.svg" width="64" height="64" alt="冻雾">](ic_weather_frostfog.png)<br>`冻雾` | [<img src="../widget-weather/yandex_dark_fg_d.svg" width="48" height="48" alt="fg_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_d.png) [<img src="../widget-weather/yandex_dark_fg_n.svg" width="48" height="48" alt="fg_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_n.png)<br>`fg_d` / `fg_n` | `FREEZING_FOG` | `ic_weather_frostfog.png` |
| [<img src="ic_weather_sandstorm.svg" width="64" height="64" alt="沙尘暴">](ic_weather_sandstorm.png)<br>`沙尘暴` | [<img src="../widget-weather/yandex_dark_fg_d.svg" width="48" height="48" alt="fg_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_d.png) [<img src="../widget-weather/yandex_dark_fg_n.svg" width="48" height="48" alt="fg_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_n.png)<br>`fg_d` / `fg_n` | `DUSTSTORM` | `ic_weather_sandstorm.png` |
| [<img src="ic_weather_floatingdust1.svg" width="64" height="64" alt="浮尘">](ic_weather_floatingdust1.png)<br>`浮尘` | [<img src="../widget-weather/yandex_dark_fg_d.svg" width="48" height="48" alt="fg_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_d.png) [<img src="../widget-weather/yandex_dark_fg_n.svg" width="48" height="48" alt="fg_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_n.png)<br>`fg_d` / `fg_n` | `DUST` | `ic_weather_floatingdust1.png` |
| [<img src="ic_weather_dustdevil.svg" width="64" height="64" alt="尘卷风">](ic_weather_dustdevil.png)<br>`尘卷风` | — | — | `ic_weather_dustdevil.png` |
| [<img src="ic_weather_sandblowing.svg" width="64" height="64" alt="扬沙">](ic_weather_sandblowing.png)<br>`扬沙` | — | — | `ic_weather_sandblowing.png` |
| [<img src="ic_weather_Severesandstorm.svg" width="64" height="64" alt="强沙尘暴">](ic_weather_Severesandstorm.png)<br>`强沙尘暴` | — | — | `ic_weather_Severesandstorm.png` |
| [<img src="ic_weather_haze.svg" width="64" height="64" alt="霾">](ic_weather_haze.png)<br>`霾` | [<img src="../widget-weather/yandex_dark_fg_d.svg" width="48" height="48" alt="fg_d">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_d.png) [<img src="../widget-weather/yandex_dark_fg_n.svg" width="48" height="48" alt="fg_n">](../../widget/src/main/res/drawable-nodpi/yandex_dark_fg_n.png)<br>`fg_d` / `fg_n` | `HAZE` | `ic_weather_haze.png` |
| [<img src="ic_weather_thundershower.svg" width="64" height="64" alt="雷阵雨">](ic_weather_thundershower.png)<br>`雷阵雨` | [<img src="../widget-weather/yandex_dark_ovc_ts_ra.svg" width="48" height="48" alt="ovc_ts_ra">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_ts_ra.png)<br>`ovc_ts_ra`<br>День и ночь | `THUNDERSTORM_RAIN` | `ic_weather_thundershower.png` |
| [<img src="ic_weather_aegis.svg" width="64" height="64" alt="雷电">](ic_weather_aegis.png)<br>`雷电` | — | — | `ic_weather_aegis.png` |
| [<img src="ic_weather_thunder.svg" width="64" height="64" alt="雷暴">](ic_weather_thunder.png)<br>`雷暴` | [<img src="../widget-weather/yandex_dark_ovc_ts_ra.svg" width="48" height="48" alt="ovc_ts_ra">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_ts_ra.png)<br>`ovc_ts_ra`<br>День и ночь | `THUNDERSTORM` | `ic_weather_thunder.png` |
| [<img src="ic_weather_thunderstormhail.svg" width="64" height="64" alt="雷阵雨伴有冰雹">](ic_weather_thunderstormhail.png)<br>`雷阵雨伴有冰雹` | [<img src="../widget-weather/yandex_dark_ovc_ts_h.svg" width="48" height="48" alt="ovc_ts_h">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_ts_h.png)<br>`ovc_ts_h`<br>День и ночь | `THUNDERSTORM_HAIL` | `ic_weather_thunderstormhail.png` |
| [<img src="ic_weather_hailstone.svg" width="64" height="64" alt="冰雹">](ic_weather_hailstone.png)<br>`冰雹` | [<img src="../widget-weather/yandex_dark_ovc_h.svg" width="48" height="48" alt="ovc_h">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_h.png)<br>`ovc_h`<br>День и ночь | `HAIL` | `ic_weather_hailstone.png` |
| [<img src="ic_weather_iceneedle.svg" width="64" height="64" alt="冰针">](ic_weather_iceneedle.png)<br>`冰针` | — | — | `ic_weather_iceneedle.png` |
| [<img src="ic_weather_icegrain.svg" width="64" height="64" alt="冰粒">](ic_weather_icegrain.png)<br>`冰粒` | [<img src="../widget-weather/yandex_dark_ovc_h.svg" width="48" height="48" alt="ovc_h">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_h.png)<br>`ovc_h`<br>День и ночь | `ICE_PELLETS` | `ic_weather_icegrain.png` |
| [<img src="ic_weather_sleet.svg" width="64" height="64" alt="雨夹雪">](ic_weather_sleet.png)<br>`雨夹雪` | [<img src="../widget-weather/yandex_dark_ovc_ra_sn.svg" width="48" height="48" alt="ovc_ra_sn">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_ra_sn.png)<br>`ovc_ra_sn`<br>День и ночь | `SLEET` | `ic_weather_sleet.png` |
| [<img src="ic_weather_spit.svg" width="64" height="64" alt="小雨">](ic_weather_spit.png)<br>`小雨` | [<img src="../widget-weather/yandex_dark_ovc__minus_ra.svg" width="48" height="48" alt="ovc_-ra">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc__minus_ra.png)<br>`ovc_-ra`<br>День и ночь | `LIGHT_RAIN` | `ic_weather_spit.png` |
| [<img src="ic_weather_moderaterain.svg" width="64" height="64" alt="中雨">](ic_weather_moderaterain.png)<br>`中雨` | — | — | `ic_weather_moderaterain.png` |
| [<img src="ic_weather_heavyrain.svg" width="64" height="64" alt="大雨">](ic_weather_heavyrain.png)<br>`大雨` | — | — | `ic_weather_heavyrain.png` |
| [<img src="ic_weather_rainstorm.svg" width="64" height="64" alt="暴雨">](ic_weather_rainstorm.png)<br>`暴雨` | [<img src="../widget-weather/yandex_dark_ovc__plus_ra.svg" width="48" height="48" alt="ovc_+ra">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc__plus_ra.png)<br>`ovc_+ra`<br>День и ночь | `HEAVY_RAIN` | `ic_weather_rainstorm.png` |
| [<img src="ic_weather_downpour.svg" width="64" height="64" alt="大暴雨">](ic_weather_downpour.png)<br>`大暴雨` | — | — | `ic_weather_downpour.png` |
| [<img src="ic_weather_extremelyheavyrainstorm.svg" width="64" height="64" alt="特大暴雨">](ic_weather_extremelyheavyrainstorm.png)<br>`特大暴雨` | — | — | `ic_weather_extremelyheavyrainstorm.png` |
| [<img src="ic_weather_lightsnow.svg" width="64" height="64" alt="小雪">](ic_weather_lightsnow.png)<br>`小雪` | [<img src="../widget-weather/yandex_dark_ovc__minus_sn.svg" width="48" height="48" alt="ovc_-sn">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc__minus_sn.png)<br>`ovc_-sn`<br>День и ночь | `LIGHT_SNOW` | `ic_weather_lightsnow.png` |
| [<img src="ic_weather_moderatesnow.svg" width="64" height="64" alt="中雪">](ic_weather_moderatesnow.png)<br>`中雪` | — | — | `ic_weather_moderatesnow.png` |
| [<img src="ic_weather_heavysnow.svg" width="64" height="64" alt="大雪">](ic_weather_heavysnow.png)<br>`大雪` | [<img src="../widget-weather/yandex_dark_ovc__plus_sn.svg" width="48" height="48" alt="ovc_+sn">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc__plus_sn.png)<br>`ovc_+sn`<br>День и ночь | `SNOWFALL` | `ic_weather_heavysnow.png` |
| [<img src="ic_weather_blizzard.svg" width="64" height="64" alt="暴雪">](ic_weather_blizzard.png)<br>`暴雪` | — | — | `ic_weather_blizzard.png` |
| [<img src="ic_weather_freezingrain.svg" width="64" height="64" alt="冻雨">](ic_weather_freezingrain.png)<br>`冻雨` | [<img src="../widget-weather/yandex_dark_ovc_ra.svg" width="48" height="48" alt="ovc_ra">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_ra.png)<br>`ovc_ra`<br>День и ночь | `FREEZING_RAIN` | `ic_weather_freezingrain.png` |
| [<img src="ic_weather_lightsnow.svg" width="64" height="64" alt="雪">](ic_weather_lightsnow.png)<br>`雪` | [<img src="../widget-weather/yandex_dark_ovc_sn.svg" width="48" height="48" alt="ovc_sn">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_sn.png)<br>`ovc_sn`<br>День и ночь | `SNOW` | `ic_weather_lightsnow.png` |
| [<img src="ic_weather_moderaterain.svg" width="64" height="64" alt="雨">](ic_weather_moderaterain.png)<br>`雨` | [<img src="../widget-weather/yandex_dark_ovc_ra.svg" width="48" height="48" alt="ovc_ra">](../../widget/src/main/res/drawable-nodpi/yandex_dark_ovc_ra.png)<br>`ovc_ra`<br>День и ночь | `RAIN` | `ic_weather_moderaterain.png` |
| [<img src="ic_weather_moderaterain.svg" width="64" height="64" alt="小到中雨">](ic_weather_moderaterain.png)<br>`小到中雨` | — | — | `ic_weather_moderaterain.png` |
| [<img src="ic_weather_heavyrain.svg" width="64" height="64" alt="中到大雨">](ic_weather_heavyrain.png)<br>`中到大雨` | — | — | `ic_weather_heavyrain.png` |
| [<img src="ic_weather_rainstorm.svg" width="64" height="64" alt="大到暴雨">](ic_weather_rainstorm.png)<br>`大到暴雨` | — | — | `ic_weather_rainstorm.png` |
| [<img src="ic_weather_moderatesnow.svg" width="64" height="64" alt="小到中雪">](ic_weather_moderatesnow.png)<br>`小到中雪` | — | — | `ic_weather_moderatesnow.png` |

Права на штатные изображения принадлежат их правообладателям; лицензия проекта
Apache 2.0 на них не распространяется. См. [сторонние материалы](../../THIRD_PARTY.md).
