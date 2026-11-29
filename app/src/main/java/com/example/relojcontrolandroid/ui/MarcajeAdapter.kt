package com.example.relojcontrolandroid.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.relojcontrolandroid.R
import com.example.relojcontrolandroid.data.Marcaje
import com.example.relojcontrolandroid.data.TipoMarcaje

/** Lista del historial: icono, tipo (Entrada o Salida) y "hora - fecha". */
class MarcajeAdapter : RecyclerView.Adapter<MarcajeAdapter.MarcajeViewHolder>() {

    private var items: List<Marcaje> = emptyList()

    fun actualizar(nuevos: List<Marcaje>) {
        items = nuevos
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MarcajeViewHolder {
        val vista = LayoutInflater.from(parent.context).inflate(R.layout.item_historial, parent, false)
        return MarcajeViewHolder(vista)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: MarcajeViewHolder, position: Int) {
        val marcaje = items[position]
        val esEntrada = marcaje.tipo == TipoMarcaje.ENTRADA
        holder.ivTipo.setImageResource(if (esEntrada) R.drawable.ic_entrada else R.drawable.ic_salida)
        holder.tvTipo.setText(if (esEntrada) R.string.tipo_entrada else R.string.tipo_salida)
        holder.tvFechaHora.text = formatearFechaHora(marcaje.fechaHoraMillis)
    }

    class MarcajeViewHolder(vista: View) : RecyclerView.ViewHolder(vista) {
        val ivTipo: ImageView = vista.findViewById(R.id.ivTipo)
        val tvTipo: TextView = vista.findViewById(R.id.tvTipo)
        val tvFechaHora: TextView = vista.findViewById(R.id.tvFechaHora)
    }
}
