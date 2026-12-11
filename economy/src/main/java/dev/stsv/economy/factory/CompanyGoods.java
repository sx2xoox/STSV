package dev.stsv.economy.factory;

import java.util.List;
import java.util.Map;

/**
 * 관리자 자산 (README "관리자 자산" 회사): what one company holds right now, copied on the main thread
 * ({@link FactoryModule#goods}) for the assets thread. Goods and the money it keeps only: the factory itself (its stage,
 * machines, land) is not valued.
 *
 * @param world    where the factory stands (null while it is being moved)
 * @param stock    the 입고장: goods put in, id -> count
 * @param rack     the 출하 랙: finished pallets, id -> count
 * @param hold     the 적재 임시 보관 (the 직원's finished pallets, waiting for the forklift)
 * @param pile     beside 1번 라인's ④
 * @param forks    on the forks of a forklift someone is driving now
 * @param making   the pallets on the lines, being made
 * @param vault    the 금고 (money put in for the upkeep)
 * @param deposits the deposits of the 수출 계약 it holds (given back when a contract is filled)
 */
public record CompanyGoods(String name, boolean second, String world, int x, int y, int z, Map<String, Integer> stock,
                           Map<String, Integer> rack, Map<String, Integer> hold, Map<String, Integer> pile, Map<String, Integer> forks,
                           List<Making> making, long vault, long deposits, int deals) {

    /** A pallet on a line: its product, its pallet item (보통, for the picture), the 원료값 put in, batches done of all. */
    public record Making(int line, String product, String pallet, long raw, int done, int batches) {}
}
