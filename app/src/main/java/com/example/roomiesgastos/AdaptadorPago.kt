package com.example.roomiesgastos

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.roomiesgastos.databinding.ItemPagoBinding

data class PagoUI(
    val usuario: String,
    val monto: Double,
    val pagado: Boolean
)

class AdaptadorPago : RecyclerView.Adapter<AdaptadorPago.VH>() {

    private val datos = mutableListOf<PagoUI>()

    fun enviar(nuevos: List<PagoUI>) {
        datos.clear()
        datos.addAll(nuevos)
        notifyDataSetChanged()
    }

    class VH(val vb: ItemPagoBinding) : RecyclerView.ViewHolder(vb.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val vb = ItemPagoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(vb)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = datos[position]

        holder.vb.textoNombre.text = item.usuario
        holder.vb.textoMonto.text = "$${item.monto}"

        holder.vb.checkPagado.isChecked = item.pagado
        holder.vb.checkPagado.isEnabled = false     // solo se marca desde DetalleGastoActividad
    }

    override fun getItemCount(): Int = datos.size
}
