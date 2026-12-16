package orange.wz.provider.tools;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static orange.wz.provider.WzAESConstant.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WzMutableKeyTests {
    @Test
    void concurrentExpansionMatchesSequentialKeyGeneration() throws Exception {
        WzMutableKey reference = new WzMutableKey(WZ_GMS_IV, DEFAULT_KEY);
        byte[] expected = new byte[32768];
        for (int i = 0; i < expected.length; i++) expected[i] = reference.get(i);
        for (int run = 0; run < 5; run++) {
            WzMutableKey shared = new WzMutableKey(WZ_GMS_IV, DEFAULT_KEY);
            try (var executor = Executors.newFixedThreadPool(8)) {
                var requests = new ArrayList<Callable<Void>>();
                for (int worker = 0; worker < 8; worker++) {
                    int start = worker * 4096;
                    requests.add(() -> {
                        for (int i = start; i < start + 4096; i++) assertEquals(expected[i], shared.get(i), "key byte " + i);
                        return null;
                    });
                }
                for (var result : executor.invokeAll(requests)) result.get();
            }
        }
    }
}
