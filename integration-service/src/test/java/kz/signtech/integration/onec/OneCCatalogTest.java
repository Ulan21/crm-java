package kz.signtech.integration.onec;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class OneCCatalogTest {

    @Test
    void topGroupClimbsToRootFolder() {
        Map<String, OneCCatalog.Folder> folders = Map.of(
                "root", new OneCCatalog.Folder("Листовые материалы", "00000000-0000-0000-0000-000000000000"),
                "mid", new OneCCatalog.Folder("Акрил", "root"),
                "leaf", new OneCCatalog.Folder("Акрил 3 мм", "mid"));

        assertThat(OneCCatalog.topGroup(folders, "leaf")).isEqualTo("Листовые материалы");
        assertThat(OneCCatalog.topGroup(folders, "unknown")).isEqualTo("Прочее");
    }

    @Test
    void cyrillicPathIsEncodedWithoutPlus() {
        assertThat(ODataClient.encodePath("AccountingRegister_Типовой/Balance(Period=datetime'2026-12-22T23:59:59')"))
                .startsWith("AccountingRegister_%D0%A2").endsWith("/Balance(Period=datetime'2026-12-22T23:59:59')");
        assertThat(ODataClient.encodeQuery("$select=Ref_Key,Артикул&$top=10")).doesNotContain("+").contains("%D0%90");
    }
}
