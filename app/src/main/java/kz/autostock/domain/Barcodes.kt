package kz.autostock.domain

import java.util.Random

/** Внутренний штрихкод магазина: «AS» + 8 цифр. Уникальность проверяет слой данных. */
fun newInternalBarcode(random: Random = Random()): String =
    "AS" + random.nextInt(100_000_000).toString().padStart(8, '0')
