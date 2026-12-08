/**
 * Invoice modal rendering and PDF generation (jsPDF).
 */
function viewInvoice(rentalId) {
  const r = window.appState.rentals.find(x => x.id === rentalId);
  if (!r) return;
  const v = window.appState.vehicles.find(x => x.plate === r.plate) || { brand: 'Vehículo', model: r.plate, type: 'Económico' };
  const c = window.appState.customers.find(x => x.id === r.customerId) || { name: 'Cliente', id: '000', phone: '-' };

  document.getElementById('invNumber').textContent = 'Factura N° FAC-' + String(r.id).padStart(4, '0');
  document.getElementById('invDate').textContent = 'Fecha: ' + (r.returnDate || new Date().toISOString().split('T')[0]);

  document.getElementById('invCustName').textContent = c.name;
  document.getElementById('invCustId').textContent = (c.docType || 'CC') + ': ' + c.id;
  document.getElementById('invCustPhone').textContent = 'Tel: ' + c.phone;

  document.getElementById('invVehInfo').textContent = `${v.brand} ${v.model} (${r.plate}) - ${v.type}`;
  document.getElementById('invPeriod').textContent = `${r.startDate} al ${r.dueDate}`;
  document.getElementById('invOperator').textContent = 'Operador: ' + (r.operator || 'Carlos Rojas');

  const sDate = new Date(r.startDate);
  const dDate = new Date(r.dueDate);
  let days = Math.ceil((dDate - sDate) / (1000 * 60 * 60 * 24));
  if (days <= 0) days = 1;

  const subtotalDays = days * r.dailyRate;
  document.getElementById('invDescDays').textContent = `Alquiler de vehículo (${v.brand} ${v.model})`;
  document.getElementById('invQtyDays').textContent = days + ' día(s)';
  document.getElementById('invUnitRate').textContent = formatCOP(r.dailyRate);
  document.getElementById('invSubtotalDays').textContent = formatCOP(subtotalDays);

  const surcharge = r.surcharge || 0;
  const rowSur = document.getElementById('invRowSurcharge');
  if (surcharge > 0) {
    rowSur.classList.remove('hidden');
    document.getElementById('invUnitSurcharge').textContent = formatCOP(surcharge);
    document.getElementById('invTotalSurcharge').textContent = formatCOP(surcharge);
  } else {
    rowSur.classList.add('hidden');
  }

  let moraDays = 0;
  const compDate = r.returnDate ? new Date(r.returnDate) : new Date();
  if (compDate > dDate) {
    moraDays = Math.ceil((compDate - dDate) / (1000 * 60 * 60 * 24));
  }
  const penalty = moraDays * 50000;
  const rowPen = document.getElementById('invRowPenalty');
  if (moraDays > 0) {
    rowPen.classList.remove('hidden');
    document.getElementById('invQtyMora').textContent = moraDays + ' día(s)';
    document.getElementById('invTotalPenalty').textContent = formatCOP(penalty);
  } else {
    rowPen.classList.add('hidden');
  }

  const grandTotal = subtotalDays + surcharge + penalty;
  const baseGravable = Math.round(grandTotal / 1.19);
  const iva = grandTotal - baseGravable;

  document.getElementById('invSubtotalGross').textContent = formatCOP(baseGravable);
  document.getElementById('invIva').textContent = formatCOP(iva);
  document.getElementById('invGrandTotal').textContent = formatCOP(grandTotal);

  window.currentInvoiceData = {
    code: 'FAC-' + String(r.id).padStart(4, '0'),
    issueDate: r.returnDate || new Date().toISOString().split('T')[0],
    custName: c.name,
    custDoc: (c.docType || 'CC') + ': ' + c.id,
    custPhone: c.phone,
    vehInfo: `${v.brand} ${v.model} (${r.plate}) - ${v.type}`,
    period: `${r.startDate} al ${r.dueDate}`,
    operator: r.operator || 'Carlos Rojas',
    descDays: `Alquiler de vehículo (${v.brand} ${v.model})`,
    days,
    dailyRate: r.dailyRate,
    subtotalDays,
    surcharge,
    moraDays,
    penalty,
    baseGravable,
    iva,
    grandTotal
  };

  document.getElementById('modalInvoice').classList.remove('hidden');
}

function downloadInvoicePDF() {
  const inv = window.currentInvoiceData;
  if (!inv) return;

  if (!window.jspdf || !window.jspdf.jsPDF) {
    showToast('No se pudo cargar el generador PDF; abriendo diálogo de impresión.', 'warning');
    window.print();
    return;
  }

  const { jsPDF } = window.jspdf;
  const doc = new jsPDF({ unit: 'mm', format: 'a4' });
  const pageW = 210;
  const margin = 16;
  const contentW = pageW - margin * 2;

  doc.setFillColor(0, 55, 176);
  doc.rect(0, 0, pageW, 34, 'F');
  doc.setTextColor(255, 255, 255);
  doc.setFont('helvetica', 'bold');
  doc.setFontSize(18);
  doc.text('Alquiler de autos', margin, 15);
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(9.5);
  doc.text('Sede principal, Neiva, Huila  |  Cra 5 # 10-20  |  PBX (608) 871-2345', margin, 23);

  doc.setFont('helvetica', 'bold');
  doc.setFontSize(12);
  doc.text('Factura N° ' + inv.code, pageW - margin, 14, { align: 'right' });
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(9.5);
  doc.text('Fecha: ' + inv.issueDate + '  |  Estado: Pagada', pageW - margin, 22, { align: 'right' });

  let y = 44;
  doc.setFillColor(242, 243, 255);
  doc.roundedRect(margin, y, contentW, 30, 3, 3, 'F');
  doc.setTextColor(67, 70, 85);
  doc.setFont('helvetica', 'bold');
  doc.setFontSize(9);
  doc.text('Datos del cliente', margin + 5, y + 7);
  doc.text('Detalles del servicio', margin + contentW / 2 + 3, y + 7);

  doc.setTextColor(19, 27, 46);
  doc.setFont('helvetica', 'bold');
  doc.setFontSize(10.5);
  doc.text(inv.custName, margin + 5, y + 14);
  doc.text(inv.vehInfo, margin + contentW / 2 + 3, y + 14);

  doc.setFont('helvetica', 'normal');
  doc.setFontSize(9.5);
  doc.setTextColor(67, 70, 85);
  doc.text(inv.custDoc, margin + 5, y + 20);
  doc.text('Tel: ' + inv.custPhone, margin + 5, y + 25.5);
  doc.text('Periodo: ' + inv.period, margin + contentW / 2 + 3, y + 20);
  doc.text('Operador: ' + inv.operator, margin + contentW / 2 + 3, y + 25.5);

  y = 84;
  doc.setFillColor(234, 237, 255);
  doc.rect(margin, y, contentW, 9, 'F');
  doc.setTextColor(19, 27, 46);
  doc.setFont('helvetica', 'bold');
  doc.setFontSize(9.5);
  doc.text('Concepto', margin + 3, y + 6);
  doc.text('Cantidad', margin + 102, y + 6, { align: 'center' });
  doc.text('Valor unit.', margin + 138, y + 6, { align: 'right' });
  doc.text('Total', pageW - margin - 3, y + 6, { align: 'right' });

  y += 15;
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(10);
  doc.text(inv.descDays, margin + 3, y);
  doc.text(inv.days + ' día(s)', margin + 102, y, { align: 'center' });
  doc.text(formatCOP(inv.dailyRate), margin + 138, y, { align: 'right' });
  doc.setFont('helvetica', 'bold');
  doc.text(formatCOP(inv.subtotalDays), pageW - margin - 3, y, { align: 'right' });

  if (inv.surcharge > 0) {
    y += 9;
    doc.setDrawColor(226, 231, 255);
    doc.line(margin, y - 5, pageW - margin, y - 5);
    doc.setFont('helvetica', 'normal');
    doc.text('Recargo especial vehículo gama alta / lujo', margin + 3, y);
    doc.text('1 servicio', margin + 102, y, { align: 'center' });
    doc.text(formatCOP(inv.surcharge), margin + 138, y, { align: 'right' });
    doc.setFont('helvetica', 'bold');
    doc.text(formatCOP(inv.surcharge), pageW - margin - 3, y, { align: 'right' });
  }

  if (inv.moraDays > 0) {
    y += 9;
    doc.setDrawColor(226, 231, 255);
    doc.line(margin, y - 5, pageW - margin, y - 5);
    doc.setTextColor(186, 26, 26);
    doc.setFont('helvetica', 'normal');
    doc.text('Penalización por mora (entrega tardía)', margin + 3, y);
    doc.text(inv.moraDays + ' día(s)', margin + 102, y, { align: 'center' });
    doc.text(formatCOP(50000), margin + 138, y, { align: 'right' });
    doc.setFont('helvetica', 'bold');
    doc.text(formatCOP(inv.penalty), pageW - margin - 3, y, { align: 'right' });
  }

  y += 14;
  doc.setDrawColor(196, 197, 215);
  doc.line(margin, y, pageW - margin, y);
  y += 8;
  doc.setTextColor(67, 70, 85);
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(10);
  doc.text('Base gravable (sin IVA):', margin + 96, y);
  doc.setTextColor(19, 27, 46);
  doc.text(formatCOP(inv.baseGravable), pageW - margin - 3, y, { align: 'right' });

  y += 7;
  doc.setTextColor(67, 70, 85);
  doc.text('IVA incluido (19%):', margin + 96, y);
  doc.setTextColor(19, 27, 46);
  doc.text(formatCOP(inv.iva), pageW - margin - 3, y, { align: 'right' });

  y += 10;
  doc.setFillColor(242, 243, 255);
  doc.roundedRect(margin + 98, y - 6, contentW - 98, 11, 2, 2, 'F');
  doc.setTextColor(0, 55, 176);
  doc.setFont('helvetica', 'bold');
  doc.setFontSize(12);
  doc.text('Total liquidado:', margin + 102, y + 1.5);
  doc.text(formatCOP(inv.grandTotal), pageW - margin - 3, y + 1.5, { align: 'right' });

  doc.setTextColor(116, 118, 134);
  doc.setFont('helvetica', 'normal');
  doc.setFontSize(8.5);
  doc.text('Factura expedida por computador. Transacción completada con éxito.', pageW / 2, 278, { align: 'center' });

  const fileName = inv.code + '.pdf';
  doc.save(fileName);
  showToast('Factura ' + fileName + ' descargada.', 'success');
}
