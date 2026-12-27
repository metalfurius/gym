package es.codeoverdose.gym.ui

internal fun nativeNavigationWidths(measured:List<Int>,available:Int,minimum:Int):List<Int> {
    require(available>=0 && minimum>0)
    if(measured.isEmpty())return emptyList()
    val intrinsic=measured.map{it.coerceAtLeast(minimum)}
    val base=if(intrinsic.sum()<=available)intrinsic else List(measured.size){minimum}
    val budget=available.coerceAtLeast(minimum*measured.size)
    val spare=budget-base.sum()
    // Preserve minimums/intrinsic widths first, then share every spare pixel.
    // This provides breathing room when possible without discarding a fit
    // merely because an arbitrary margin could not be afforded.
    return base.mapIndexed{index,width->width+spare/measured.size+if(index<spare%measured.size)1 else 0}
}

