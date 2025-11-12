package com.example.roomiesgastos

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.example.roomiesgastos.databinding.ItemGastoBinding
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

data class GastoUI(
    val id: String,
    val titulo: String,
    val categoria: String,
    val monto: Double,
    val vencimientoMs: Long?,
    // 👇 nuevo: estado de MI participación en este gasto (true=pagado, false=pendiente, null=desconocido)
    val miPagado: Boolean? = null
)

class AdaptadorGasto(
    private val onClick: (GastoUI) -> Unit = {}
) : RecyclerView.Adapter<AdaptadorGasto.VH>() {

    private val datos = mutableListOf<GastoUI>()

    fun enviar(nuevos: List<GastoUI>) {
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = datos.size
            override fun getNewListSize() = nuevos.size
            override fun areItemsTheSame(o: Int, n: Int) = datos[o].id == nuevos[n].id
            override fun areContentsTheSame(o: Int, n: Int) = datos[o] == nuevos[n]
        })
        datos.clear()
        datos.addAll(nuevos)
        diff.dispatchUpdatesTo(this)
    }

    inner class VH(val vb: ItemGastoBinding) : RecyclerView.ViewHolder(vb.root) {
        fun bind(item: GastoUI) {
            val formato = NumberFormat.getCurrencyInstance()
            vb.textoTitulo.text = item.titulo
            vb.textoCategoria.text = item.categoria.uppercase(Locale.getDefault())
            vb.textoMonto.text = formato.format(item.monto)

            vb.textoVencimiento.text = item.vencimientoMs?.let {
                val sdf = SimpleDateFormat("dd MMM", Locale.getDefault())
                "Vence: ${sdf.format(Date(it))}"
            } ?: ""

            // 👇 Chip de estado (miPagado: true/false/null)
            when (item.miPagado) {
                true -> {
                    vb.chipEstado.visibility = android.view.View.VISIBLE
                    vb.chipEstado.text = "Pagado"
                    vb.chipEstado.isEnabled = false
                }
                false -> {
                    vb.chipEstado.visibility = android.view.View.VISIBLE
                    vb.chipEstado.text = "Pendiente"
                    vb.chipEstado.isEnabled = false
                }
                else -> {
                    vb.chipEstado.visibility = android.view.View.GONE
                }
            }

            vb.root.setOnClickListener { onClick(item) }
        }
    }


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val vb = ItemGastoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(vb)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(datos[position])
    override fun getItemCount(): Int = datos.size
}
