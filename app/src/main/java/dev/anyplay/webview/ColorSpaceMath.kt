package dev.anyplay.webview

import kotlin.math.*

/** Opaque sRGB at the UI boundary. OKLab uses D65, CSS CIELAB uses D50. */
internal data class Lab(val l:Double, val a:Double, val b:Double) {
    val chroma get() = hypot(a,b)
    val hue get() = if (chroma < 1e-6) 0.0 else (Math.toDegrees(atan2(b,a))+360)%360

    companion object {
        fun polar(l:Double,c:Double,h:Double) = Lab(l,c*cos(Math.toRadians(h)),c*sin(Math.toRadians(h)))

        fun from(color:Int, ok:Boolean = true):Lab {
            val (r,g,b) = channels(color).map { if (it <= .04045) it/12.92 else ((it+.055)/1.055).pow(2.4) }
            if (!ok) {
                fun f(t:Double) = if(t>216.0/24389) cbrt(t) else (24389.0/27*t+16)/116
                val x=f((.43606574*r+.38515147*g+.14307845*b)/.96429568)
                val y=f(.22249319*r+.71688705*g+.06061976*b)
                val z=f((.01392390*r+.09708129*g+.71409936*b)/.82510460)
                return Lab(116*y-16,500*(x-y),200*(y-z))
            }
            val u=cbrt(.4122214708*r+.5363325363*g+.0514459929*b)
            val v=cbrt(.2119034982*r+.6806995451*g+.1073969566*b)
            val w=cbrt(.0883024619*r+.2817188376*g+.6299787005*b)
            return Lab(.2104542553*u+.793617785*v-.0040720468*w,
                1.9779984951*u-2.428592205*v+.4505937099*w,
                .0259040371*u+.7827717662*v-.808675766*w)
        }
    }

    private fun linear(ok:Boolean):DoubleArray {
        fun cube(x:Double)=x*x*x
        if (!ok) {
            fun inv(x:Double)=if(x>6.0/29) cube(x) else (116*x-16)*27/24389
            val fy=(l+16)/116
            val x=.96429568*inv(fy+a/500)
            val y=inv(fy)
            val z=.82510460*inv(fy-b/200)
            return doubleArrayOf(3.13413596*x-1.61738633*y-.49066195*z,
                -.9787955*x+1.91625457*y+.03344273*z,.07195538*x-.22897683*y+1.40538606*z)
        }
        val u=cube(l+.3963377774*a+.2158037573*b)
        val v=cube(l-.1055613458*a-.0638541728*b)
        val w=cube(l-.0894841775*a-1.291485548*b)
        return doubleArrayOf(4.0767416621*u-3.3077115913*v+.2309699292*w,
            -1.2684380046*u+2.6097574011*v-.3413193965*w,
            -.0041960863*u-.7034186147*v+1.707614701*w)
    }

    fun rgb(ok:Boolean=true):Int {
        // Reduce chroma at fixed hue and lightness when outside the device gamut.
        var values=linear(ok)
        if (values.any { it < -1e-5 || it > 1.00001 }) {
            var lo=0.0
            var hi=1.0
            repeat(18) {
                val mid=(lo+hi)/2
                if (Lab(l,a*mid,b*mid).linear(ok).all { it in 0.0..1.0 }) lo=mid else hi=mid
            }
            values=Lab(l,a*lo,b*lo).linear(ok)
        }
        val (r,g,b)=values.map { if(it<=.0031308) 12.92*it else 1.055*it.pow(1/2.4)-.055 }
        return opaqueRgb(r,g,b)
    }
}

internal fun channels(color:Int) = listOf(16,8,0).map { (color ushr it and 255)/255.0 }
internal fun opaqueRgb(r:Double,g:Double,b:Double):Int {
    fun byte(x:Double)=(255*x.coerceIn(0.0,1.0)).roundToInt()
    return -0x1000000 or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
}
