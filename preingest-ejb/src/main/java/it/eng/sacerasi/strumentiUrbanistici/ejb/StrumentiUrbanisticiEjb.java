/*
 * Engineering Ingegneria Informatica S.p.A.
 *
 * Copyright (C) 2023 Regione Emilia-Romagna <p/> This program is free software: you can
 * redistribute it and/or modify it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option)
 * any later version. <p/> This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU Affero General Public License for more details. <p/> You should
 * have received a copy of the GNU Affero General Public License along with this program. If not,
 * see <https://www.gnu.org/licenses/>.
 */
package it.eng.sacerasi.strumentiUrbanistici.ejb;

import it.eng.paginator.helper.LazyListHelper;
import it.eng.parer.objectstorage.dto.BackendStorage;
import it.eng.parer.objectstorage.dto.ObjectStorageBackend;
import it.eng.parer.objectstorage.helper.BackendHelper;
import it.eng.sacerasi.common.Constants;
import it.eng.sacerasi.entity.*;
import it.eng.sacerasi.grantEntity.OrgAmbiente;
import it.eng.sacerasi.grantEntity.OrgEnte;
import it.eng.sacerasi.grantEntity.OrgStrut;
import it.eng.sacerasi.grantEntity.SIOrgEnteSiam;
import it.eng.sacerasi.messages.MessaggiHelper;
import it.eng.sacerasi.strumentiUrbanistici.dto.RicercaStrumentiUrbanisticiDTO;
import it.eng.sacerasi.util.DateUtil;
import it.eng.sacerasi.util.GenericDto;
import it.eng.sacerasi.viewEntity.PigVSuCheck;
import it.eng.sacerasi.viewEntity.PigVSuLisDocsPiano;
import it.eng.sacerasi.web.helper.ConfigurationHelper;
import it.eng.sacerasi.web.util.ComboGetter;

import static it.eng.sacerasi.web.util.ComboGetter.CAMPO_FLAG;
import static it.eng.sacerasi.web.util.ComboGetter.CAMPO_VALORE;

import it.eng.sacerasi.web.util.Utils;
import it.eng.sacerasi.ws.replicaUtente.ejb.ModificaUtenteEjb;
import it.eng.spagoLite.db.base.BaseTableInterface;
import it.eng.spagoLite.db.base.row.BaseRow;
import it.eng.spagoLite.db.base.table.BaseTable;
import it.eng.spagoLite.db.decodemap.DecodeMapIF;
import it.eng.spagoLite.db.oracle.decode.DecodeMap;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import javax.ejb.EJB;
import javax.ejb.LocalBean;
import javax.ejb.Stateless;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;
import it.eng.parer.objectstorage.exceptions.BackendException;
import it.eng.parer.objectstorage.exceptions.ObjectStorageException;
import it.eng.sacerasi.annullamento.ejb.AnnullamentoEjb;
import it.eng.sacerasi.entity.PigObject;
import it.eng.sacerasi.entity.PigStrumUrbDocumentiStorage;
import it.eng.sacerasi.entity.PigStrumUrbStoricoStati;
import it.eng.sacerasi.exception.ParerInternalError;
import it.eng.sacerasi.exception.ParerUserError;
import it.eng.sacerasi.job.invioSU.ejb.InvioSUHelper;
import it.eng.sacerasi.sisma.dto.DocUploadDto;
import it.eng.sacerasi.slite.gen.tablebean.PigStrumUrbStoricoStatiTableBean;
import it.eng.sacerasi.web.ejb.MonitoraggioEjb;
import it.eng.sacerasi.web.helper.MonitoraggioHelper;
import it.eng.sacerasi.web.util.Transform;

import java.lang.reflect.InvocationTargetException;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * @author MIacolucci
 */
@SuppressWarnings("rawtypes")
@Stateless
@LocalBean
public class StrumentiUrbanisticiEjb {

    Logger log = LoggerFactory.getLogger(StrumentiUrbanisticiEjb.class);

    public static final String TIPO_UNIONE = "UNIONE";
    @EJB
    private StrumentiUrbanisticiHelper strumentiUrbanisticiHelper;
    @EJB
    private ModificaUtenteEjb modificaUtenteHelper;
    @EJB
    private MessaggiHelper messaggiHelper;
    @EJB
    private BackendHelper backendHelper;
    @EJB
    private ConfigurationHelper configurationHelper;
    @EJB
    private LazyListHelper lazyListHelper;
    @EJB
    private InvioSUHelper invioSUHelper;
    @EJB
    private MonitoraggioEjb monitoraggioEjb;
    @EJB
    private MonitoraggioHelper monitoraggioHelper;
    @EJB
    private AnnullamentoEjb annullamentoEjb;

    public BaseTableInterface findTipiStrumentiUrbanisticiTB() {
        BaseTable tab = new BaseTable();
        List<String> valori = strumentiUrbanisticiHelper.findTipiStrumentiUrbanistici();
        for (String str : valori) {
            BaseRow riga = new BaseRow();
            riga.setString("nm_tipo_strumento_urbanistico", str);
            tab.add(riga);
        }
        return tab;
    }

    public BaseTable findSUByVersAndStatesTB(RicercaStrumentiUrbanisticiDTO rDTO,
            BigDecimal idVers) {
        return lazyListHelper.getTableBean(strumentiUrbanisticiHelper.findSUEnte(rDTO, idVers),
                this::suResultsToTable);
    }

    public BaseTable findSUStatesTBUfficioUrbanistica(RicercaStrumentiUrbanisticiDTO rDTO) {
        return lazyListHelper.getTableBean(strumentiUrbanisticiHelper.findSUUfficio(rDTO, null),
                this::suResultsToTable);
    }

    private BaseTable suResultsToTable(List<Object[]> sus) {
        BaseTable strumUrbTable = new BaseTable();

        if (sus != null && !sus.isEmpty()) {
            for (Object[] su : sus) {
                PigStrumentiUrbanistici pigStrumentiUrbanistici = (PigStrumentiUrbanistici) su[0];
                PigStrumUrbPianoStato pigStrumUrbPianoStato = (PigStrumUrbPianoStato) su[1];
                // MAC 41355 - oltre a "s" e "p", la query seleziona esplicitamente come alias
                // scalari
                // (AS nmEnte, dtCreazione, cdKey, ...) tutte le colonne ordinabili della lista:
                // il paginator lazy appende "ORDER BY <camelCase(colonna)>" alla query solo con
                // il nome colonna, senza qualificarlo con l'alias dell'entità (s./p.); senza un
                // alias scalare corrispondente nel select, Oracle risponde con ORA-00904.
                // Gli alias da su[3] in poi servono solo a questo scopo e non vengono riletti qui.
                String nmEnte = (String) su[2];

                BaseRow riga = new BaseRow();
                riga.setBigDecimal("id_strumenti_urbanistici",
                        new BigDecimal(pigStrumentiUrbanistici.getIdStrumentiUrbanistici()));
                riga.setString("nm_ente", nmEnte);
                riga.setString("nm_tipo_strumento_urbanistico",
                        pigStrumUrbPianoStato.getNmTipoStrumentoUrbanistico());
                riga.setString("ti_fase_strumento", pigStrumUrbPianoStato.getTiFaseStrumento());
                riga.setBigDecimal("anno",
                        new BigDecimal(pigStrumentiUrbanistici.getAnno().longValueExact()));
                riga.setString("cd_key", pigStrumentiUrbanistici.getCdKey());
                riga.setString("ti_stato", pigStrumentiUrbanistici.getTiStato().name());
                riga.setString("ds_descrizione", pigStrumentiUrbanistici.getDsDescrizione());
                riga.setTimestamp("dt_creazione",
                        new java.sql.Timestamp(pigStrumentiUrbanistici.getDtCreazione().getTime()));
                riga.setBigDecimal("dimensione", strumentiUrbanisticiHelper
                        .getDimensioneDocumentiBySU(pigStrumentiUrbanistici));
                // Accende o meno il download del rapporto di versamento
                if (pigStrumentiUrbanistici.getTiStato().name()
                        .equals(PigStrumentiUrbanistici.TiStato.VERSATO.name())
                        || pigStrumentiUrbanistici.getTiStato().name()
                                .equals(PigStrumentiUrbanistici.TiStato.COMPLETATO.name())
                        || strumentiUrbanisticiHelper.existsStatoStorico(
                                BigDecimal.valueOf(
                                        pigStrumentiUrbanistici.getIdStrumentiUrbanistici()),
                                PigStrumentiUrbanistici.TiStato.VERSATO.name())) {
                    riga.setString("download", "download");
                }
                // MEV 40110
                if (pigStrumentiUrbanistici.getTiStato().name()
                        .equals(PigStrumentiUrbanistici.TiStato.COMPLETATO.name())) {
                    riga.setString("download_urbanistica", "download");
                }
                if (pigStrumentiUrbanistici.getFlInviatoAEnte().equals(Constants.DB_TRUE)
                        && pigStrumentiUrbanistici.getCdRepertorio() != null
                        && pigStrumentiUrbanistici.getAnnoProtocollo() != null
                        && pigStrumentiUrbanistici.getCdProtocollo() != null) {
                    riga.setString("id_versamento_urbanistica",
                            pigStrumentiUrbanistici.getAnnoProtocollo() + "_"
                                    + pigStrumentiUrbanistici.getCdRepertorio() + "_"
                                    + pigStrumentiUrbanistici.getCdProtocollo());
                }

                strumUrbTable.add(riga);
            }
        }

        return strumUrbTable;
    }

    // Cosidera solo i documenti caricati NON CANCELLATI !
    public List<DocStrumDto> findDocumentiCaricatiPerIdSUDto(
            PigStrumentiUrbanistici pigStrumentiUrbanistici) {
        ArrayList<DocStrumDto> al = new ArrayList<>();
        PigStrumUrbPianoStato pigStrumUrbPianoStato = pigStrumentiUrbanistici
                .getPigStrumUrbPianoStato();
        List<PigStrumUrbDocumenti> listaDoc = pigStrumentiUrbanistici.getPigStrumUrbDocumentis();
        for (PigStrumUrbDocumenti pigStrumUrbDocumenti : listaDoc) {
            if (pigStrumUrbDocumenti.getFlDeleted().equals(Constants.DB_FALSE)) {
                DocStrumDto dto = new DocStrumDto();
                dto.setDimensione(pigStrumUrbDocumenti.getDimensione());
                dto.setNumFileCaricati(pigStrumUrbDocumenti.getNumFiles() == null ? 0
                        : pigStrumUrbDocumenti.getNumFiles().intValueExact());
                dto.setNmFileOrig(pigStrumUrbDocumenti.getNmFileOrig());
                PigStrumUrbValDoc pigStrumUrbValDoc = pigStrumUrbDocumenti.getPigStrumUrbValDoc();
                dto.setNmTipoDocumento(pigStrumUrbValDoc.getNmTipoDocumento());
                PigStrumUrbPianoDocReq pigStrumUrbPianoDocReq = strumentiUrbanisticiHelper
                        .getPigStrumUrbPianoDocReq(pigStrumUrbPianoStato, pigStrumUrbValDoc);
                dto.setObbligatorio(
                        pigStrumUrbPianoDocReq.getFlDocObbligatorio().equals(Constants.DB_TRUE));
                dto.setCdErr(pigStrumUrbDocumenti.getCdErr());
                dto.setDsErr(pigStrumUrbDocumenti.getDsErr());
                dto.setFlEsitoVerifica(
                        pigStrumUrbDocumenti.getFlEsitoVerifica().equals(Constants.DB_TRUE));
                dto.setDtCaricamento(pigStrumUrbDocumenti.getDtCaricamento());
                // MEV25704 - Aggiunto l'eventuale report di verifica file.
                dto.setBlReport(pigStrumUrbDocumenti.getBlReport());
                al.add(dto);
            }
        }
        return al;
    }

    /*
     * Torna un array du tre Object dove il primo è una BaseTableInterface, il secondo una stringa e
     * il terzo un ArrayList di stringhe con i messaggi per i doc obbligatori non caricati
     */
    public Object[] findDocumentiCaricatiPerIdSUTB(BigDecimal idStrum) {
        StringBuilder sb = new StringBuilder();
        BaseTable table = new BaseTable();
        ArrayList<String> alObbNonCaricati = new ArrayList<>();
        ArrayList<String> alDocInErrore = new ArrayList<>();

        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrum);
        PigStrumUrbPianoStato pigStrumUrbPianoStato = pigStrumentiUrbanistici
                .getPigStrumUrbPianoStato();
        List<DocUploadDto> listaUpload = findPigVSuLisDocsPianoByTipoStrumentoFase(
                pigStrumentiUrbanistici, pigStrumUrbPianoStato.getNmTipoStrumentoUrbanistico(),
                pigStrumUrbPianoStato.getTiFaseStrumento());
        List<DocStrumDto> lCaricati = findDocumentiCaricatiPerIdSUDto(pigStrumentiUrbanistici);
        /*
         * Se il doc è stato caricato lo mette nel TableBean altrimenti accoda alla stringa da
         * visualizzare per gli altri documenti facoltativi ancora da caricare
         */
        for (DocUploadDto docUploadDto : listaUpload) {
            BaseRow riga = null;
            boolean trovatoTraICaricati = false;
            DocStrumDto dto = null;
            // Cerca il doc tra i caricati...
            for (DocStrumDto docStrumDto : lCaricati) {
                if (docStrumDto.getNmTipoDocumento().equals(docUploadDto.getNmTipoDocumento())) {
                    trovatoTraICaricati = true;
                    dto = docStrumDto;
                    break;
                }
            } // Uscito dall'analisi della ricerca nei caricati...
            if (trovatoTraICaricati) { // Lo mette nella lista dei caricati obbligatori
                riga = new BaseRow();
                riga.setBigDecimal("id_strum_urb_documenti", dto.getIdStrumUrbDocumenti());
                riga.setString("nm_tipo_documento", dto.getNmTipoDocumento());
                riga.setString("nm_file_orig", dto.getNmFileOrig());
                riga.setString("fl_obbligatorio",
                        (dto.isObbligatorio() ? Constants.DB_TRUE : Constants.DB_FALSE));
                riga.setBigDecimal("num_files", new BigDecimal(dto.getNumFileCaricati()));
                riga.setString("dimensione",
                        Utils.convertBytesToFormattedString(dto.getDimensione()));
                riga.setString("cd_err", dto.getCdErr());
                riga.setString("ds_err", dto.getDsErr());
                riga.setString("fl_esito_verifica",
                        (dto.isFlEsitoVerifica() ? Constants.DB_TRUE : Constants.DB_FALSE));
                riga.setTimestamp("dt_caricamento",
                        new java.sql.Timestamp(dto.getDtCaricamento().getTime()));

                // MEV25704 - se è presente un report della verifica fatta sui file, permettine il
                // download
                if (dto.getBlReport() != null) {
                    riga.setString("download_bl_report", "download");
                }

                table.add(riga);
                if (dto.getDsErr() != null && !dto.getDsErr().equals("")) {
                    alDocInErrore.add(dto.getDsErr());
                }
            } else { // Aggiunge alla lista dei messaggi da stampare per i doc obbligatori non
                // caricati
                if (docUploadDto.isObbligatorio()) {
                    alObbNonCaricati.add(String.format(
                            "Il file zip %s non è stato caricato. Impossibile procedere al versamento.",
                            docUploadDto.getNmTipoDocumento()));
                } else {
                    sb.append(docUploadDto.getNmTipoDocumento()).append(", ");
                }
            }
        }
        // Oggetti di ritorno...
        Object[] ogg = new Object[4];
        ogg[0] = table;
        // toglie l'ultima virgola!
        if (sb.length() > 0) {
            ogg[1] = sb.substring(0, sb.length() - 2);
        } else {
            ogg[1] = sb.toString();
        }
        ogg[2] = alObbNonCaricati;
        ogg[3] = alDocInErrore;
        return ogg;
    }

    public BaseTableInterface findPigStrumUrbPianoStatoByNomeTipoTB(String nomeTipo) {
        BaseTable tab = new BaseTable();
        List<PigStrumUrbPianoStato> valori = strumentiUrbanisticiHelper
                .findPigStrumUrbPianoStatoByNomeTipo(nomeTipo);
        for (PigStrumUrbPianoStato str : valori) {
            BaseRow riga = new BaseRow();
            riga.setString("ti_fase_Strumento", str.getTiFaseStrumento());
            tab.add(riga);
        }
        return tab;
    }

    public Long getIdPigStrumUrbPianoStatoByNomeTipoByTipoAndFase(String nmTipoStrumentoUrbanistico,
            String tiFaseStrumento) {
        Long id = null;
        PigStrumUrbPianoStato p = strumentiUrbanisticiHelper
                .getPigStrumUrbPianoStatoByNomeTipoByTipoAndFase(nmTipoStrumentoUrbanistico,
                        tiFaseStrumento);
        if (p != null) {
            id = p.getIdStrumUrbPianoStato();
        }
        return id;
    }

    public String getXmlRichiestaRappVersByIdStrumUrb(BigDecimal id, boolean estraiRapportoAgenzia,
            SUDto dto) {
        String xml = null;
        Object[] ogg = strumentiUrbanisticiHelper.findDatiAmbienteByIdSU(id, estraiRapportoAgenzia,
                dto);
        PigStrumentiUrbanistici pigStrumentiUrbanistici = (PigStrumentiUrbanistici) ogg[0];
        OrgStrut orgStrut = (OrgStrut) ogg[1];
        OrgEnte orgEnte = (OrgEnte) ogg[2];
        OrgAmbiente orgAmbiente = (OrgAmbiente) ogg[3];
        String versione = configurationHelper
                .getValoreParamApplicByApplic(Constants.NmParamApplic.VERSIONE_XML_RECUP_UD.name());
        String loginname = configurationHelper
                .getValoreParamApplicByApplic(Constants.NmParamApplic.USERID_RECUP_UD.name());

        String numero = strumentiUrbanisticiHelper.estraiAttoDaIdentificativo(
                pigStrumentiUrbanistici.getCdKey()) + "_" + pigStrumentiUrbanistici.getNumero();
        String anno = pigStrumentiUrbanistici.getAnno().toString();

        if (estraiRapportoAgenzia) {
            numero = pigStrumentiUrbanistici.getCdRepertorio() + "_"
                    + pigStrumentiUrbanistici.getCdProtocollo();
            anno = pigStrumentiUrbanistici.getAnnoProtocollo().toString();
        }

        xml = "<Recupero>\n" + "  <Versione>" + versione + "</Versione>\n" + "  <Versatore>\n"
                + "    <Ambiente>" + orgAmbiente.getNmAmbiente() + "</Ambiente>\n" + "    <Ente>"
                + orgEnte.getNmEnte() + "</Ente>\n" + "    <Struttura>" + orgStrut.getNmStrut()
                + "</Struttura>\n" + "    <UserID>" + loginname + "</UserID>    \n"
                + "  </Versatore>\n" + "  <Chiave>\n" + "    <Numero>" + numero + "</Numero>\n"
                + "    <Anno>" + anno + "</Anno>\n"
                + "    <TipoRegistro>STRUMENTI URBANISTICI</TipoRegistro>    \n" + "  </Chiave>\n"
                + "</Recupero> \n" + " ";
        return xml;
    }

    public SUDto getSUById(BigDecimal id) {
        PigStrumentiUrbanistici su = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, id);
        PigStrumUrbPianoStato ps = su.getPigStrumUrbPianoStato();
        SUDto dto = new SUDto();
        dto.setIdStrumentiUrbanistici(su.getIdStrumentiUrbanistici());
        dto.setAnno(su.getAnno());
        dto.setData(su.getData());
        dto.setDtCreazione(su.getDtCreazione());
        dto.setDtStato(su.getDtStato());
        dto.setCdKey(su.getCdKey());
        dto.setNmTipoStrumentoUrbanistico(ps.getNmTipoStrumentoUrbanistico());
        dto.setNumero(su.getNumero());
        dto.setOggetto(su.getOggetto());
        dto.setDsDescrizione(su.getDsDescrizione());
        dto.setTiFaseStrumento(ps.getTiFaseStrumento());
        dto.setTiStato(su.getTiStato().name());
        dto.setDtStato(su.getDtStato());
        StrumentiUrbanisticiHelper.DatiAnagraficiDto datiDto = getDatiVersatoreByIdVers(
                new BigDecimal(su.getPigVer().getIdVers()));
        dto.setDatiAnagraficiDto(datiDto);
        // MEV26936
        PigStrumUrbAtto pigStrumUrbAtto = strumentiUrbanisticiHelper.findPigStrumUrbAtto(
                datiDto.getTipologia(),
                strumentiUrbanisticiHelper.estraiAttoDaIdentificativo(su.getCdKey()));
        dto.setTiAtto(pigStrumUrbAtto);

        // MEV37524
        dto.setIdVers(BigDecimal.valueOf(su.getPigVer().getIdVers()));

        // MEV 30026
        dto.setIdPuc((su.getIdPuc() != null) ? BigDecimal.valueOf(su.getIdPuc()) : null);
        dto.setAnnoProtocollo(su.getAnnoProtocollo());
        dto.setCdProtocollo(su.getCdProtocollo());
        dto.setDtProtocollo(su.getDtProtocollo());
        dto.setNrBurert(su.getNrBurert());
        dto.setDtBurert(su.getDtBurert());
        dto.setCdRepertorio(su.getCdRepertorio());

        // MEV 40123
        dto.setClassificaUrb(su.getClassificaUrb());
        dto.setIdFascicoloUrb(su.getIdFascicoloUrb());
        dto.setOggettoFascicoloUrb(su.getOggettoFascicoloUrb());
        dto.setIdSottofascicoloUrb(su.getIdSottofascicoloUrb());
        dto.setOggettoSottofascicoloUrb(su.getOggettoSottofascicoloUrb());
        dto.setAnnoFascicolo(su.getAnnoFascicolo());

        dto.setCdErr(su.getCdErr());
        dto.setDsErr(su.getDsErr());
        List<PigStrumUrbCollegamenti> lista = su.getPigStrumUrbCollegamentis();
        int t = 0;
        for (PigStrumUrbCollegamenti pigStrumUrbCollegamenti : lista) {
            switch (t) {
            case 0:
                dto.setAnnoCollegato1(pigStrumUrbCollegamenti.getAnno());
                dto.setIdentificativoCollegato1(pigStrumUrbCollegamenti.getNumero());
                dto.setFaseCollegata1(
                        pigStrumUrbCollegamenti.getPigStrumUrbPianoStato().getTiFaseStrumento());
                break;
            case 1:
                dto.setAnnoCollegato2(pigStrumUrbCollegamenti.getAnno());
                dto.setIdentificativoCollegato2(pigStrumUrbCollegamenti.getNumero());
                dto.setFaseCollegata2(
                        pigStrumUrbCollegamenti.getPigStrumUrbPianoStato().getTiFaseStrumento());
            }
            t++;
        }
        return dto;
    }

    public StrumentiUrbanisticiHelper.DatiAnagraficiDto getDatiVersatoreByIdVers(BigDecimal id) {
        return strumentiUrbanisticiHelper.getDatiAnagraficiByIdVers(id);
    }

    public SUDto inserisciStrumentoUrbanistico(SUDto dto) {
        PigVers pigVers = strumentiUrbanisticiHelper.findById(PigVers.class, dto.getIdVers());

        PigStrumentiUrbanistici pigStrumentiUrbanistici = new PigStrumentiUrbanistici();

        PigStrumUrbPianoStato pigStrumUrbPianoStato = strumentiUrbanisticiHelper
                .getPigStrumUrbPianoStatoByNomeTipoByTipoAndFase(
                        dto.getNmTipoStrumentoUrbanistico(), dto.getTiFaseStrumento());

        // MEV 26936
        pigStrumentiUrbanistici.setCdKey(String.format("%d_%s_%s", dto.getAnno().longValueExact(),
                dto.getTiAtto().getCdNome(), Utils.normalizzaNomeFile(dto.getNumero())));

        PigStrumentiUrbanistici esisteAltroSu = strumentiUrbanisticiHelper
                .getSUByVersAndCdKey(pigVers, pigStrumentiUrbanistici.getCdKey());
        if (esisteAltroSu != null) {
            dto.addWarnMessage(StringUtils.replace(
                    messaggiHelper.retrievePigErrore("PING-ERRSU20").getDsErrore(), "{0}",
                    esisteAltroSu.getCdKey()));
        } else {
            PigAmbienteVers pigAmbienteVers = pigVers.getPigAmbienteVer();
            pigStrumentiUrbanistici.setPigVer(pigVers);
            pigStrumentiUrbanistici.setPigStrumUrbPianoStato(pigStrumUrbPianoStato);
            pigStrumentiUrbanistici.setTiStato(PigStrumentiUrbanistici.TiStato.BOZZA);
            pigStrumentiUrbanistici.setDsDescrizione(dto.getDsDescrizione());
            dto.setDtCreazione(new Date());
            pigStrumentiUrbanistici.setDtCreazione(dto.getDtCreazione());
            pigStrumentiUrbanistici.setData(dto.getData());
            pigStrumentiUrbanistici.setIamUser(modificaUtenteHelper.getIamUser(dto.getIdUserIam()));
            pigStrumentiUrbanistici.setAnno(dto.getAnno());
            pigStrumentiUrbanistici.setNumero(dto.getNumero());
            pigStrumentiUrbanistici
                    .setCdKeyOs(String.format("%s/%s/%s", pigAmbienteVers.getNmAmbienteVers(),
                            pigVers.getNmVers(), pigStrumentiUrbanistici.getCdKey()));
            pigStrumentiUrbanistici
                    .setOggetto(String.format("Strumento urbanistico %s - %s di %s del %s",
                            dto.getNmTipoStrumentoUrbanistico(), pigStrumentiUrbanistici.getCdKey(),
                            pigVers.getNmVers(),
                            DateUtil.formatDateWithSlash(pigStrumentiUrbanistici.getData())));

            pigStrumentiUrbanistici
                    .setCdKeyOs(String.format("%s/%s/%s", pigAmbienteVers.getNmAmbienteVers(),
                            pigVers.getNmVers(), pigStrumentiUrbanistici.getCdKey()));
            // MEV #20062: Strumenti urbanistici: modifiche all'interfaccia di versamento
            pigStrumentiUrbanistici.setOggetto(calcolaOggetto(pigVers, pigStrumentiUrbanistici,
                    dto.getNmTipoStrumentoUrbanistico()));
            dto.setDtStato(new Date());
            pigStrumentiUrbanistici.setDtStato(dto.getDtStato());
            pigStrumentiUrbanistici.setFlInviatoAEnte(
                    dto.isFlInviatoAEnte() ? Constants.DB_TRUE : Constants.DB_FALSE);
            strumentiUrbanisticiHelper.insertEntity(pigStrumentiUrbanistici, true);
            dto.setIdStrumentiUrbanistici(pigStrumentiUrbanistici.getIdStrumentiUrbanistici());
            dto.setCdKey(pigStrumentiUrbanistici.getCdKey());
            dto.setOggetto(pigStrumentiUrbanistici.getOggetto());
            dto.setDsDescrizione(pigStrumentiUrbanistici.getDsDescrizione());
            dto.setTiStato(pigStrumentiUrbanistici.getTiStato().name());
            // Inserisce gli eventuali nuovi collegamenti
            creaCollegamenti(dto, pigStrumentiUrbanistici, pigStrumUrbPianoStato);
        }
        return dto;
    }

    public SUDto modificaStrumentoUrbanistico(SUDto dto)
            throws BackendException {
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findByIdWithLock(PigStrumentiUrbanistici.class, dto.getIdStrumentiUrbanistici());
        PigStrumUrbPianoStato pigStrumUrbPianoStato = strumentiUrbanisticiHelper
                .getPigStrumUrbPianoStatoByNomeTipoByTipoAndFase(
                        dto.getNmTipoStrumentoUrbanistico(), dto.getTiFaseStrumento());

        String newCdKey = String.format("%d_%s_%s", dto.getAnno().longValueExact(),
                dto.getTiAtto().getCdNome(), Utils.normalizzaNomeFile(dto.getNumero()));

        String oldCdKey = pigStrumentiUrbanistici.getCdKey();
        PigVers pigVers = pigStrumentiUrbanistici.getPigVer();
        if (!oldCdKey.equals(newCdKey)
                && strumentiUrbanisticiHelper.getSUByVersAndCdKey(pigVers, newCdKey) != null) {
            dto.addWarnMessage(messaggiHelper.retrievePigErrore("PING-ERRSU20").getDsErrore());
        }

        if (!dto.existsMessages()) {
            // MEV 27352 - cancella i documenti se tipo progetto o fase progetto sono stati
            // modificati
            if (!pigStrumentiUrbanistici.getPigStrumUrbPianoStato().getNmTipoStrumentoUrbanistico()
                    .equals(dto.getNmTipoStrumentoUrbanistico())
                    || !pigStrumentiUrbanistici.getPigStrumUrbPianoStato().getTiFaseStrumento()
                            .equals(dto.getTiFaseStrumento())) {

                // Inizia a rimuovere i doc da SO fleggandoli come cancellati
                List<PigStrumUrbDocumenti> l = pigStrumentiUrbanistici.getPigStrumUrbDocumentis();
                for (PigStrumUrbDocumenti pigStrumUrbDocumenti : l) {
                    if (pigStrumUrbDocumenti.getPigStrumUrbDocumentiStorage() != null) {
                        // MEV 34843
                        PigStrumUrbDocumentiStorage pigStrumUrbDocumentiStorage = pigStrumUrbDocumenti
                                .getPigStrumUrbDocumentiStorage();
                        BackendStorage backend = backendHelper
                                .getBackend(pigStrumUrbDocumentiStorage.getIdDecBackend());
                        try {
                            ObjectStorageBackend config = backendHelper
                                    .getObjectStorageConfigurationForStrumentiUrbanistici(
                                            backend.getBackendName(),
                                            pigStrumUrbDocumentiStorage.getNmBucket());
                            backendHelper.deleteS3Object(config,
                                    pigStrumUrbDocumentiStorage.getCdKeyFile());
                        } catch (ObjectStorageException e) {
                            log.warn("Errore nella cancellazione del file da S3: {}",
                                    pigStrumUrbDocumentiStorage.getCdKeyFile(), e);
                        }

                        PigStrumUrbDocumenti pigStrumUrbDocumentiLock = strumentiUrbanisticiHelper
                                .findByIdWithLock(PigStrumUrbDocumenti.class,
                                        pigStrumUrbDocumenti.getIdStrumUrbDocumenti());
                        pigStrumUrbDocumentiLock.setFlDeleted(Constants.DB_TRUE);
                    }
                }
            }

            pigStrumentiUrbanistici.setPigStrumUrbPianoStato(pigStrumUrbPianoStato);
            if (pigStrumentiUrbanistici.getTiStato()
                    .equals(PigStrumentiUrbanistici.TiStato.ERRORE)) {
                // MEV 31096
                strumentiUrbanisticiHelper.creaStatoStorico(pigStrumentiUrbanistici,
                        pigStrumentiUrbanistici.getTiStato().name(),
                        pigStrumentiUrbanistici.getDtStato(), "");

                pigStrumentiUrbanistici.setTiStato(PigStrumentiUrbanistici.TiStato.BOZZA);
            }
            pigStrumentiUrbanistici.setData(dto.getData());
            pigStrumentiUrbanistici.setIamUser(modificaUtenteHelper.getIamUser(dto.getIdUserIam()));
            pigStrumentiUrbanistici.setAnno(dto.getAnno());
            pigStrumentiUrbanistici.setNumero(dto.getNumero());
            pigStrumentiUrbanistici.setCdKey(newCdKey);
            pigStrumentiUrbanistici
                    .setOggetto(String.format("Strumento urbanistico %s - %s di %s del %s",
                            dto.getNmTipoStrumentoUrbanistico(), pigStrumentiUrbanistici.getCdKey(),
                            pigVers.getNmVers(),
                            DateUtil.formatDateWithSlash(pigStrumentiUrbanistici.getData())));
            pigStrumentiUrbanistici.setDsDescrizione(dto.getDsDescrizione());
            pigStrumentiUrbanistici.setOggetto(calcolaOggetto(pigVers, pigStrumentiUrbanistici,
                    dto.getNmTipoStrumentoUrbanistico()));
            pigStrumentiUrbanistici.setFlInviatoAEnte(
                    dto.isFlInviatoAEnte() ? Constants.DB_TRUE : Constants.DB_FALSE);

            dto.setDtStato(new Date());
            dto.setDtCreazione(pigStrumentiUrbanistici.getDtCreazione());
            pigStrumentiUrbanistici.setDtStato(dto.getDtStato());
            // Rimuove i vecchi collegamenti
            List<PigStrumUrbCollegamenti> cols = pigStrumentiUrbanistici
                    .getPigStrumUrbCollegamentis();
            for (PigStrumUrbCollegamenti col : cols) {
                strumentiUrbanisticiHelper.removeEntity(col, true);
            }
            // Inserisce gli eventuali nuovi collegamenti
            creaCollegamenti(dto, pigStrumentiUrbanistici, pigStrumUrbPianoStato);

            dto.setCdKey(pigStrumentiUrbanistici.getCdKey());
            dto.setOggetto(pigStrumentiUrbanistici.getOggetto());
            dto.setTiStato(pigStrumentiUrbanistici.getTiStato().name());

        }
        return dto;
    }

    private String calcolaOggetto(PigVers pigVers, PigStrumentiUrbanistici pigStrumentiUrbanistici,
            String nomeStrumentoUrbanistico) {
        BigDecimal idEnteSiam = pigVers.getIdEnteConvenz();
        SIOrgEnteSiam sIOrgEnteSiam = strumentiUrbanisticiHelper.findById(SIOrgEnteSiam.class,
                idEnteSiam);
        return String.format("%s - %s %s del %s", sIOrgEnteSiam.getNmEnteSiam(),
                nomeStrumentoUrbanistico, pigStrumentiUrbanistici.getCdKey(),
                DateUtil.formatDateWithSlash(pigStrumentiUrbanistici.getData()));
    }

    private void creaCollegamenti(SUDto dto, PigStrumentiUrbanistici pigStrumentiUrbanistici,
            PigStrumUrbPianoStato pigStrumUrbPianoStato) {
        if (dto.getAnnoCollegato1() != null) {
            PigStrumUrbCollegamenti col = new PigStrumUrbCollegamenti();
            col.setAnno(dto.getAnnoCollegato1());
            col.setNumero(dto.getIdentificativoCollegato1());
            col.setPigStrumentiUrbanistici(pigStrumentiUrbanistici);
            PigStrumUrbPianoStato piano = strumentiUrbanisticiHelper
                    .getPigStrumUrbPianoStatoByNomeTipoByTipoAndFase(
                            pigStrumUrbPianoStato.getNmTipoStrumentoUrbanistico(),
                            dto.getFaseCollegata1());
            col.setPigStrumUrbPianoStato(piano);
            strumentiUrbanisticiHelper.insertEntity(col, true);
        }
        if (dto.getAnnoCollegato2() != null) {
            PigStrumUrbCollegamenti col = new PigStrumUrbCollegamenti();
            col.setAnno(dto.getAnnoCollegato2());
            col.setNumero(dto.getIdentificativoCollegato2());
            col.setPigStrumentiUrbanistici(pigStrumentiUrbanistici);
            PigStrumUrbPianoStato piano = strumentiUrbanisticiHelper
                    .getPigStrumUrbPianoStatoByNomeTipoByTipoAndFase(
                            pigStrumUrbPianoStato.getNmTipoStrumentoUrbanistico(),
                            dto.getFaseCollegata2());
            col.setPigStrumUrbPianoStato(piano);
            strumentiUrbanisticiHelper.insertEntity(col, true);
        }
    }

    public void cancellaSU(BigDecimal idStrumentoUrbanistico)
            throws BackendException {
        PigStrumentiUrbanistici su = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrumentoUrbanistico);
        // Rimuove i doc da SO
        List<PigStrumUrbDocumenti> l = su.getPigStrumUrbDocumentis();
        for (PigStrumUrbDocumenti pigStrumUrbDocumenti : l) {
            if (pigStrumUrbDocumenti.getPigStrumUrbDocumentiStorage() != null) {
                PigStrumUrbDocumentiStorage pigStrumUrbDocumentiStorage = pigStrumUrbDocumenti
                        .getPigStrumUrbDocumentiStorage();
                BackendStorage backend = backendHelper
                        .getBackend(pigStrumUrbDocumentiStorage.getIdDecBackend());
                try {
                    ObjectStorageBackend config = backendHelper
                            .getObjectStorageConfigurationForStrumentiUrbanistici(
                                    backend.getBackendName(),
                                    pigStrumUrbDocumentiStorage.getNmBucket());

                    if (backendHelper.doesS3ObjectExist(config,
                            pigStrumUrbDocumentiStorage.getCdKeyFile())) {
                        this.backendHelper.deleteS3Object(config,
                                pigStrumUrbDocumentiStorage.getCdKeyFile());
                    }
                } catch (ObjectStorageException e) {
                    log.warn("Errore nella cancellazione del file da S3: {}",
                            pigStrumUrbDocumentiStorage.getCdKeyFile(), e);
                }

                strumentiUrbanisticiHelper.removeEntity(pigStrumUrbDocumentiStorage, true);
            }
        }
        strumentiUrbanisticiHelper.removeEntity(su, true);
    }

    public boolean versaStrumentoUrbanistico(BigDecimal idStrumentoUrbanistico,
            long idUserIamCorrente, boolean versatoAEnte) {
        boolean retOk = false;
        // Locca SU e tutti i suoi DOC!!
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findByIdWithLock(PigStrumentiUrbanistici.class, idStrumentoUrbanistico);
        List<PigStrumUrbDocumenti> docs = pigStrumentiUrbanistici.getPigStrumUrbDocumentis();
        for (PigStrumUrbDocumenti doc : docs) {
            strumentiUrbanisticiHelper.findByIdWithLock(PigStrumUrbDocumenti.class,
                    doc.getIdStrumUrbDocumenti());
        }
        PigVSuCheck pigVSuCheck = strumentiUrbanisticiHelper
                .getDatiNavigazionePerSU(idStrumentoUrbanistico);
        if (pigVSuCheck.getFlFileMancante().equals(Constants.DB_FALSE)
                && pigVSuCheck.getFlVerificaErrata().equals(Constants.DB_FALSE)
                && pigVSuCheck.getFlVerificaInCorso().equals(Constants.DB_FALSE)) {

            // MEV 31096
            strumentiUrbanisticiHelper.creaStatoStorico(pigStrumentiUrbanistici,
                    pigStrumentiUrbanistici.getTiStato().name(),
                    pigStrumentiUrbanistici.getDtStato(), "");

            pigStrumentiUrbanistici.setTiStato(PigStrumentiUrbanistici.TiStato.RICHIESTA_INVIO);
            if (pigStrumentiUrbanistici.getIamUser().getIdUserIam() != idUserIamCorrente) {
                pigStrumentiUrbanistici.setIamUser(
                        strumentiUrbanisticiHelper.findById(IamUser.class, idUserIamCorrente));
            }
            retOk = true;
        }
        pigStrumentiUrbanistici.setDtStato(new Date());

        // MEV 30026 - gestione flag versamento a ente
        pigStrumentiUrbanistici
                .setFlInviatoAEnte(versatoAEnte ? Constants.DB_TRUE : Constants.DB_FALSE);

        return retOk;
    }

    public void riportaInBozza(BigDecimal idStrumentoUrbanistico) {
        // Locca SU e tutti i suoi DOC!!
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findByIdWithLock(PigStrumentiUrbanistici.class, idStrumentoUrbanistico);

        // MEV 31096
        strumentiUrbanisticiHelper.aggiornaStato(pigStrumentiUrbanistici,
                PigStrumentiUrbanistici.TiStato.BOZZA);
    }

    // MEV29495 e MEV39622 - ora elenca solo gli SU in stato COMPLETATO
    public DecodeMap findNumeriByVersAnnoTipoSUFaseSoloVersati(BigDecimal idPigVers,
            BigDecimal anno, String nmTipoStrumento, String fase) {
        PigVers pigVers = strumentiUrbanisticiHelper.findById(PigVers.class, idPigVers);
        List<PigStrumentiUrbanistici> strumenti = strumentiUrbanisticiHelper
                .findNumeriByVersAnnoTipoSUFase(pigVers, anno, nmTipoStrumento, fase);

        DecodeMap strumentiDecodeMap = new DecodeMap();
        BaseTable bt = new BaseTable();
        for (PigStrumentiUrbanistici strumento : strumenti) {
            BaseRow br = new BaseRow();
            br.setString(CAMPO_FLAG, strumento.getCdKey());
            br.setString(CAMPO_VALORE, strumento.getCdKey());
            bt.add(br);
        }
        strumentiDecodeMap.populatedMap(bt, CAMPO_VALORE, CAMPO_FLAG);

        return strumentiDecodeMap;
    }

    public String cancellaDoc(BigDecimal idStrumentoUrbanistico, String nmFileOrig)
            throws ObjectStorageException, BackendException {
        String str = null;
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrumentoUrbanistico);
        if (pigStrumentiUrbanistici.getTiStato().equals(PigStrumentiUrbanistici.TiStato.BOZZA)
                || pigStrumentiUrbanistici.getTiStato()
                        .equals(PigStrumentiUrbanistici.TiStato.ERRORE)) {

            pigStrumentiUrbanistici.setTiStato(PigStrumentiUrbanistici.TiStato.BOZZA); // RIMETTE IN
            // BOZZA
            PigStrumUrbDocumenti pigStrumUrbDocumenti = strumentiUrbanisticiHelper
                    .getPigStrumUrbDocumentiBySuNmFileOrig(pigStrumentiUrbanistici, nmFileOrig);
            pigStrumUrbDocumenti = strumentiUrbanisticiHelper.findByIdWithLock(
                    PigStrumUrbDocumenti.class, pigStrumUrbDocumenti.getIdStrumUrbDocumenti());
            pigStrumUrbDocumenti.setFlDeleted(Constants.DB_TRUE);
            if (pigStrumUrbDocumenti.getPigStrumUrbDocumentiStorage() != null) {
                // MEV 34843
                PigStrumUrbDocumentiStorage pigStrumUrbDocumentiStorage = pigStrumUrbDocumenti
                        .getPigStrumUrbDocumentiStorage();
                BackendStorage backend = backendHelper
                        .getBackend(pigStrumUrbDocumentiStorage.getIdDecBackend());
                ObjectStorageBackend config = backendHelper
                        .getObjectStorageConfigurationForStrumentiUrbanistici(
                                backend.getBackendName(),
                                pigStrumUrbDocumentiStorage.getNmBucket());
                backendHelper.deleteS3Object(config, pigStrumUrbDocumentiStorage.getCdKeyFile());
            }
        } else {
            str = "Non è possibile eliminare un file di uno strumento urbanistico già inviato";
        }
        return str;
    }

    public List<DocUploadDto> findPigVSuLisDocsPianoByTipoStrumentoFase(
            PigStrumentiUrbanistici pigStrumentiUrbanistici, String nmTipoStrumento,
            String tiFaseStrumento) {
        List<PigStrumUrbDocumenti> listaDoc = pigStrumentiUrbanistici.getPigStrumUrbDocumentis();
        ArrayList<DocUploadDto> al = new ArrayList<>();
        List<PigVSuLisDocsPiano> l = strumentiUrbanisticiHelper
                .findPigVSuLisDocsPianoByTipoStrumentoFase(nmTipoStrumento, tiFaseStrumento);
        for (PigVSuLisDocsPiano pigVSuLisDocsPiano : l) {
            DocUploadDto dto = new DocUploadDto();
            dto.setNmTipoDocumento(
                    pigVSuLisDocsPiano.getPigVSuLisDocsPianoId().getNmTipoDocumento());
            dto.setObbligatorio(
                    pigVSuLisDocsPiano.getFlDocObbligatorio().equals(Constants.DB_TRUE));
            dto.setPrincipale(pigVSuLisDocsPiano.getFlDocPrincipale().equals(Constants.DB_TRUE));
            al.add(dto);
            // determina se esiste un doc già inserito
            for (PigStrumUrbDocumenti pigStrumUrbDocumenti : listaDoc) {
                if (pigStrumUrbDocumenti.getPigStrumUrbValDoc().getNmTipoDocumento()
                        .equals(dto.getNmTipoDocumento())
                        && pigStrumUrbDocumenti.getFlDeleted().equals(Constants.DB_FALSE)) {
                    dto.setNmFileOrig(pigStrumUrbDocumenti.getNmFileOrig());
                    dto.setCdErr(pigStrumUrbDocumenti.getCdErr());
                    dto.setDsErr(pigStrumUrbDocumenti.getDsErr());
                    dto.setDimensione(pigStrumUrbDocumenti.getDimensione());
                    dto.setDimensioneStringa(
                            Utils.convertBytesToFormattedString(dto.getDimensione()));
                    dto.setDataDoc(DateUtil
                            .formatDateWithSlashAndTime(pigStrumUrbDocumenti.getDtCaricamento()));
                    if (pigStrumUrbDocumenti.getFlEsitoVerifica() != null) {
                        dto.setFlEsitoVerifica(
                                (pigStrumUrbDocumenti.getFlEsitoVerifica().equals("S")));
                    }
                    break;
                }
            }
        }
        return al;

    }

    public List<DocUploadDto> findPigVSuLisDocsPianoByTipoStrumentoFase(
            BigDecimal idStrumentiUrbanistici, String nmTipoStrumento, String tiFaseStrumento) {
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrumentiUrbanistici);
        return findPigVSuLisDocsPianoByTipoStrumentoFase(pigStrumentiUrbanistici, nmTipoStrumento,
                tiFaseStrumento);
    }

    /* Determina il nome del file secondo Object Storage */
    public String getFileOsNameBySU(BigDecimal idStrumentiUrbanistici, String nomeFileOriginale) {
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrumentiUrbanistici);
        return pigStrumentiUrbanistici.getCdKeyOs() + "_"
                + Utils.eliminaPunteggiatureSpaziNomeFile(nomeFileOriginale);
    }

    public NavigazioneStrumDto getDatiNavigazionePerSU(BigDecimal idSu) {
        NavigazioneStrumDto dto = new NavigazioneStrumDto();
        PigVSuCheck pigVSuCheck = strumentiUrbanisticiHelper.getDatiNavigazionePerSU(idSu);
        if (pigVSuCheck != null) {
            dto.setFileMancante((pigVSuCheck.getFlFileMancante() != null
                    && pigVSuCheck.getFlFileMancante().equals(Constants.DB_TRUE)));
            dto.setVerificaErrata((pigVSuCheck.getFlVerificaErrata() != null
                    && pigVSuCheck.getFlVerificaErrata().equals(Constants.DB_TRUE)));
            dto.setVerificaInCorso((pigVSuCheck.getFlVerificaInCorso() != null
                    && pigVSuCheck.getFlVerificaInCorso().equals(Constants.DB_TRUE)));
        }
        return dto;
    }

    public JSONObject retrievePigErroreLikeAsJsonString(String codLike) {
        JSONObject jsonObject = new JSONObject();
        try {
            List<PigErrore> l = messaggiHelper.retrievePigErroreLike(codLike);
            for (PigErrore pigErrore : l) {
                jsonObject.put(pigErrore.getCdErrore(), pigErrore.getDsErrore());
            }
        } catch (JSONException ex) {
            log.error("Errore nella composizione del JSONObject", ex);
        }
        return jsonObject;
    }

    public void salvaDescrizioneStrumento(BigDecimal idStrumento, String descrizione) {
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrumento);
        pigStrumentiUrbanistici.setDsDescrizione(descrizione);
    }

    /* DTOs */
    public DocStrumDto salvaTipoDocumento(DocStrumDto dto)
            throws ObjectStorageException, BackendException {
        PigStrumUrbDocumenti pigStrumUrbDocumenti = new PigStrumUrbDocumenti();
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, dto.getIdStrumentiUrbanistici());
        if (pigStrumentiUrbanistici.getTiStato().equals(PigStrumentiUrbanistici.TiStato.ERRORE)) {
            pigStrumentiUrbanistici.setTiStato(PigStrumentiUrbanistici.TiStato.BOZZA);
        }
        PigStrumUrbValDoc pigStrumUrbValDoc = strumentiUrbanisticiHelper
                .getPigStrumUrbValDocByNomeTipoDoc(dto.getNmTipoDocumento());
        pigStrumUrbDocumenti.setPigStrumentiUrbanistici(pigStrumentiUrbanistici);
        pigStrumUrbDocumenti.setPigStrumUrbValDoc(pigStrumUrbValDoc);
        pigStrumUrbDocumenti.setNmFileOrig(dto.getNmFileOrig());
        pigStrumUrbDocumenti.setDimensione(dto.getDimensione());
        pigStrumUrbDocumenti.setDtCaricamento(new Date());
        pigStrumUrbDocumenti.setFlDeleted(Constants.DB_FALSE);
        pigStrumUrbDocumenti.setFlEsitoVerifica(Constants.DB_FALSE);

        // MEV 34843
        BackendStorage backendForStrumentiUrbanistici = backendHelper
                .getBackendForStrumentiUrbanistici();
        ObjectStorageBackend config = backendHelper
                .getObjectStorageConfigurationForStrumentiUrbanistici(
                        backendForStrumentiUrbanistici.getBackendName());

        PigStrumUrbDocumentiStorage psuds = new PigStrumUrbDocumentiStorage();
        psuds.setIdDecBackend(backendForStrumentiUrbanistici.getBackendId());
        psuds.setNmTenant(configurationHelper.getValoreParamApplicByApplic(
                it.eng.sacerasi.common.Constants.TENANT_OBJECT_STORAGE));
        psuds.setNmBucket(config.getBucket());
        psuds.setCdKeyFile(dto.getNmFileOs());
        psuds.setPigStrumUrbDocumenti(pigStrumUrbDocumenti);

        pigStrumUrbDocumenti.setPigStrumUrbDocumentiStorage(psuds);

        strumentiUrbanisticiHelper.insertEntity(pigStrumUrbDocumenti, true);
        dto.setIdStrumUrbDocumenti(new BigDecimal(pigStrumUrbDocumenti.getIdStrumUrbDocumenti()));
        return dto;
    }

    // MEV31096
    public PigStrumUrbStoricoStatiTableBean getPigStrumUrbStoricoStatiFromPigObjectTableBean(
            BigDecimal idObject) throws ParerUserError {
        PigStrumUrbStoricoStatiTableBean table = new PigStrumUrbStoricoStatiTableBean();
        List<PigStrumUrbStoricoStati> list = strumentiUrbanisticiHelper
                .PigStrumUrbStoricoStatiFromStrumentoUrbanistico(idObject);
        if (list != null && !list.isEmpty()) {
            try {
                table = (PigStrumUrbStoricoStatiTableBean) Transform.entities2TableBean(list);
            } catch (ClassNotFoundException | NoSuchMethodException | InstantiationException
                    | IllegalAccessException | IllegalArgumentException
                    | InvocationTargetException ex) {
                String msg = "Errore durante il recupero della lista di stati dello strumento urbanistico "
                        + ExceptionUtils.getRootCauseMessage(ex);
                log.error(msg, ex);
                throw new ParerUserError(msg);
            }
        }
        return table;
    }

    // Torna la deodemap con i due stati per il recupero errori
    public DecodeMapIF getNuoviStatiPerRecuperoErroriDM(BigDecimal idStrumentoUrbanistico) {
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idStrumentoUrbanistico);
        if (pigStrumentiUrbanistici.getFlInviatoAEnte().equals(Constants.DB_TRUE)) {
            // È già stato inviato all'ente quindi si sta versando in ufficio
            return ComboGetter.getMappaOrdinalGenericEnum("ti_nuovo_stato",
                    PigStrumentiUrbanistici.TiStato.RICHIESTA_INVIO,
                    PigStrumentiUrbanistici.TiStato.VERSATO);
        } else {
            // Non ancora inviato a ente
            return ComboGetter.getMappaOrdinalGenericEnum("ti_nuovo_stato",
                    PigStrumentiUrbanistici.TiStato.BOZZA,
                    PigStrumentiUrbanistici.TiStato.RICHIESTA_INVIO);
        }
    }

    public Date recuperoErroreSU(BigDecimal idSu, String nuovoStato)
            throws ParerUserError, ParerInternalError {
        PigStrumentiUrbanistici pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idSu);

        recuperaErroriPerOggettiGenerati(pigStrumentiUrbanistici.getIdStrumentiUrbanistici());

        pigStrumentiUrbanistici = strumentiUrbanisticiHelper.aggiornaStato(pigStrumentiUrbanistici,
                PigStrumentiUrbanistici.TiStato.valueOf(nuovoStato));

        // MEV 30026
        if (nuovoStato.equals(PigStrumentiUrbanistici.TiStato.BOZZA.name())) {
            // Se si riporta in bozza, allora si resetta anche il flag di invio a ente
            pigStrumentiUrbanistici = strumentiUrbanisticiHelper
                    .aggiornaInviatoEnteInNuovaTransazione(pigStrumentiUrbanistici, false);
        }

        return pigStrumentiUrbanistici.getDtStato();
    }

    private void recuperaErroriPerOggettiGenerati(long idSu)
            throws ParerUserError, ParerInternalError {
        PigStrumentiUrbanistici pigSu = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, idSu);
        PigVers vers = pigSu.getPigVer();
        String cdKey = pigSu.getCdKey();
        boolean isPadreAnnullato = false;

        // MEV 30026 - se la SU è stata inviata a ente, allora l'oggetto padre è quello dell'ufficio
        // urbanistico, altrimenti è quello dell'ente
        if (pigSu.getFlInviatoAEnte().equals(Constants.DB_TRUE)) {
            String idUfficioUrbanistico = configurationHelper
                    .getValoreParamApplicByApplic(Constants.ID_UFFICIO_URBANISTICO);
            vers = strumentiUrbanisticiHelper.findById(PigVers.class,
                    new BigDecimal(idUfficioUrbanistico));
            cdKey = strumentiUrbanisticiHelper.getCdKeyPerUfficio(pigSu);
        }

        if (invioSUHelper.existsPigObjectPerVersatore(vers.getIdVers(), cdKey)) {
            PigObject pigObjectPadre = invioSUHelper
                    .getPigObjectPerVersatoreStrumUrb(vers.getIdVers(), cdKey);
            BigDecimal idObjectPadre = BigDecimal.valueOf(pigObjectPadre.getIdObject());
            BigDecimal idTipoObjectPadre = BigDecimal
                    .valueOf(pigObjectPadre.getPigTipoObject().getIdTipoObject());
            Constants.StatoOggetto stato = Constants.StatoOggetto
                    .valueOf(pigObjectPadre.getTiStatoObject());

            switch (stato) {
            case ERRORE_TRASFORMAZIONE:
                // Setto in errore il padre (CHIUSO_ERR_TRASFORMAZIONE o
                // CHIUSO_ERR_VERSAMENTO_A_PING) e poi lo
                // annullo.
                monitoraggioEjb.recuperaErrore(idObjectPadre,
                        Constants.StatoOggetto.CHIUSO_ERR_TRASFORMAZIONE.name(),
                        Constants.StatoOggetto.CHIUSO_ERR_TRASFORMAZIONE.name(), idTipoObjectPadre);
                annullamentoOggettoDaSU(idObjectPadre);
                isPadreAnnullato = true;
                break;
            case ERRORE_VERSAMENTO_A_PING:
                // Setto in errore il padre (CHIUSO_ERR_TRASFORMAZIONE o
                // CHIUSO_ERR_VERSAMENTO_A_PING) e poi lo
                // annullo.
                monitoraggioEjb.recuperaErrore(idObjectPadre,
                        Constants.StatoOggetto.CHIUSO_ERR_VERSAMENTO_A_PING.name(),
                        Constants.StatoOggetto.CHIUSO_ERR_VERSAMENTO_A_PING.name(),
                        idTipoObjectPadre);
                annullamentoOggettoDaSU(idObjectPadre);
                isPadreAnnullato = true;
                break;
            case CHIUSO_ERR_TRASFORMAZIONE:
            case CHIUSO_ERR_VERSAMENTO_A_PING:
            case CHIUSO_ERR_NOTIF:
                // Annullo il padre.
                annullamentoOggettoDaSU(idObjectPadre);
                isPadreAnnullato = true;
                break;
            default:
                break;
            }

            if (!isPadreAnnullato) {
                // Se il padre non era da annullare, allora forse uno dei figli.
                List<PigObject> pigObjectsFigli = monitoraggioHelper.getFigliWithStatus(
                        pigObjectPadre.getIdObject(),
                        Constants.StatoOggetto.CHIUSO_ERR_SCHED.name(),
                        Constants.StatoOggetto.CHIUSO_ERR_CODA.name(),
                        Constants.StatoOggetto.CHIUSO_ERR_VERS.name(),
                        Constants.StatoOggetto.CHIUSO_ERR_NOTIF.name());

                for (PigObject pigObjectFiglio : pigObjectsFigli) {
                    BigDecimal idObjectFiglio = BigDecimal.valueOf(pigObjectFiglio.getIdObject());
                    annullamentoOggettoDaSU(idObjectFiglio);
                }
            }
        }
    }

    private void annullamentoOggettoDaSU(BigDecimal idObject)
            throws ParerUserError, ParerInternalError {
        String errore = monitoraggioEjb.preAnnullamentoSetupNewTx(idObject);

        if (errore != null) {
            throw new ParerUserError("Errore inaspettato nel recupero dell'errore");
        } else {
            annullamentoEjb.annullaOggetto(idObject, false, false,
                    "Recupero errore da interfaccia Strumenti Urbanistici", "");
        }
    }

    public String getOggettoStrumentoUrbanistico(BigDecimal idStrumentoUrbanistico) {
        return (strumentiUrbanisticiHelper.findById(PigStrumentiUrbanistici.class,
                idStrumentoUrbanistico)).getOggetto();
    }

    public boolean existsCondizioniInvio(BigDecimal idStrumentoUrbanistico) {
        PigVSuCheck check = strumentiUrbanisticiHelper.findViewById(PigVSuCheck.class,
                idStrumentoUrbanistico);
        // Controlli sui documenti dello strumento urbanistico attraverso i valori della vista
        if (check.getFlVerificaErrata().equals("1") || check.getFlVerificaInCorso().equals("1")
                || check.getFlFileMancante().equals("1")) {
            return false;
        }
        return true;
    }

    public boolean existsVerificaInCorso(BigDecimal idStrumentoUrbanistico) {
        PigVSuCheck check = strumentiUrbanisticiHelper.findViewById(PigVSuCheck.class,
                idStrumentoUrbanistico);
        // Controlli sui documenti dello strumento urbanistico attraverso i valori della vista
        return check.getFlVerificaInCorso().equals("1");
    }

    public boolean existsPigStrumUrbDocumenti(BigDecimal idStrumentoUrbanistico) {
        return strumentiUrbanisticiHelper.existsPigStrumUrbDocumenti(idStrumentoUrbanistico);
    }

    /*
     * Determina se il versatore passato è di tipo UFFICIO_URBANISTICA, ENTE oppure nessuno dei due
     * (NULL)
     */
    public Enum<Constants.TipoVersatoreStrumentiUrbanistici> getTipoVersatore(BigDecimal id) {
        PigVers pigVers = strumentiUrbanisticiHelper.getPigVersById(id);
        return strumentiUrbanisticiHelper.getTipoVersatore(pigVers);
    }

    // MEV 30026
    public SUDto salvaDatiUfficioUrbanistica(SUDto dto) {
        PigStrumentiUrbanistici strumentiUrbanistici = strumentiUrbanisticiHelper
                .findById(PigStrumentiUrbanistici.class, dto.getIdStrumentiUrbanistici());

        strumentiUrbanistici.setIdPuc(dto.getIdPuc() != null ? dto.getIdPuc().longValue() : null);
        strumentiUrbanistici.setNrBurert(dto.getNrBurert());
        strumentiUrbanistici.setDtBurert(dto.getDtBurert());
        strumentiUrbanistici.setCdRepertorio(dto.getCdRepertorio());
        strumentiUrbanistici.setAnnoProtocollo(dto.getAnnoProtocollo());
        strumentiUrbanistici.setCdProtocollo(dto.getCdProtocollo());
        strumentiUrbanistici.setDtProtocollo(dto.getDtProtocollo());

        strumentiUrbanistici.setClassificaUrb(dto.getClassificaUrb());
        strumentiUrbanistici.setAnnoFascicolo(dto.getAnnoFascicolo());
        strumentiUrbanistici.setIdFascicoloUrb(dto.getIdFascicoloUrb());
        strumentiUrbanistici.setOggettoFascicoloUrb(dto.getOggettoFascicoloUrb());
        strumentiUrbanistici.setIdSottofascicoloUrb(dto.getIdSottofascicoloUrb());
        strumentiUrbanistici.setOggettoSottofascicoloUrb(dto.getOggettoSottofascicoloUrb());

        return dto;
    }

    // MEV 30026
    public boolean controllaUnivocitaDatiUfficio(BigDecimal idStrumentoUrbanistico,
            String registroUfficio, BigDecimal annoUfficio, String numeroUfficio) {
        if (registroUfficio == null || annoUfficio == null || numeroUfficio == null) {
            return true;
        }

        List<PigStrumentiUrbanistici> pigStrumentiUrbanisticis = strumentiUrbanisticiHelper
                .findPigStrumentiUrbanisticiByVersAndDatiUfficio(idStrumentoUrbanistico,
                        registroUfficio, annoUfficio, numeroUfficio);

        return pigStrumentiUrbanisticis.isEmpty();
    }

    public static class NavigazioneStrumDto extends GenericDto {

        private boolean verificaInCorso;
        private boolean verificaErrata;
        private boolean fileMancante;

        public boolean isVerificaInCorso() {
            return verificaInCorso;
        }

        public void setVerificaInCorso(boolean verificaInCorso) {
            this.verificaInCorso = verificaInCorso;
        }

        public boolean isVerificaErrata() {
            return verificaErrata;
        }

        public void setVerificaErrata(boolean verificaErrata) {
            this.verificaErrata = verificaErrata;
        }

        public boolean isFileMancante() {
            return fileMancante;
        }

        public void setFileMancante(boolean fileMancante) {
            this.fileMancante = fileMancante;
        }
    }

    public static class DocStrumDto extends GenericDto {

        private BigDecimal idStrumUrbDocumenti;
        private BigDecimal idStrumentiUrbanistici;
        private BigDecimal dimensione;
        private int numFileCaricati;
        private String nmFileOrig;
        private String nmFileOs;
        private String nmTipoDocumento;
        private boolean obbligatorio;
        private String cdErr;
        private String dsErr;
        private boolean flEsitoVerifica;
        private Date dtCaricamento;
        private String blReport;

        public String getBlReport() {
            return blReport;
        }

        public void setBlReport(String blReport) {
            this.blReport = blReport;
        }

        public BigDecimal getIdStrumUrbDocumenti() {
            return idStrumUrbDocumenti;
        }

        public void setIdStrumUrbDocumenti(BigDecimal idStrumUrbDocumenti) {
            this.idStrumUrbDocumenti = idStrumUrbDocumenti;
        }

        public BigDecimal getIdStrumentiUrbanistici() {
            return idStrumentiUrbanistici;
        }

        public void setIdStrumentiUrbanistici(BigDecimal idStrumentiUrbanistici) {
            this.idStrumentiUrbanistici = idStrumentiUrbanistici;
        }

        public int getNumFileCaricati() {
            return numFileCaricati;
        }

        public void setNumFileCaricati(int numFileCaricati) {
            this.numFileCaricati = numFileCaricati;
        }

        public String getNmFileOrig() {
            return nmFileOrig;
        }

        public void setNmFileOrig(String nmFileOrig) {
            this.nmFileOrig = nmFileOrig;
        }

        public String getNmFileOs() {
            return nmFileOs;
        }

        public void setNmFileOs(String nmFileOs) {
            this.nmFileOs = nmFileOs;
        }

        public String getNmTipoDocumento() {
            return nmTipoDocumento;
        }

        public void setNmTipoDocumento(String nmTipoDocumento) {
            this.nmTipoDocumento = nmTipoDocumento;
        }

        public BigDecimal getDimensione() {
            return dimensione;
        }

        public void setDimensione(BigDecimal dimensione) {
            this.dimensione = dimensione;
        }

        public boolean isObbligatorio() {
            return obbligatorio;
        }

        public void setObbligatorio(boolean obbligatorio) {
            this.obbligatorio = obbligatorio;
        }

        public String getCdErr() {
            return cdErr;
        }

        public void setCdErr(String cdErr) {
            this.cdErr = cdErr;
        }

        public String getDsErr() {
            return dsErr;
        }

        public void setDsErr(String dsErr) {
            this.dsErr = dsErr;
        }

        public boolean isFlEsitoVerifica() {
            return flEsitoVerifica;
        }

        public void setFlEsitoVerifica(boolean flEsitoVerifica) {
            this.flEsitoVerifica = flEsitoVerifica;
        }

        public Date getDtCaricamento() {
            return dtCaricamento;
        }

        public void setDtCaricamento(Date dtCaricamento) {
            this.dtCaricamento = dtCaricamento;
        }

    }

    public static class SUDto extends GenericDto {

        private long idStrumentiUrbanistici;
        private BigDecimal idVers;
        private String tiStato;
        private String dsDescrizione;
        private Date dtStato;
        private Date dtCreazione;
        private Date data;
        private BigDecimal priorita;
        private long idUserIam;
        private BigDecimal anno;
        private String numero;
        private String nmAmbienteVers;
        private String nmTipoStrumentoUrbanistico;
        private String tiFaseStrumento;
        private String cdKey;
        private String oggetto;
        private PigStrumUrbAtto tiAtto;
        private BigDecimal annoCollegato1;
        private BigDecimal annoCollegato2;
        private String identificativoCollegato1;
        private String identificativoCollegato2;
        private String faseCollegata1;
        private String faseCollegata2;
        private String cdErr;
        private String dsErr;

        // MEV 30036 - dati ufficio urbanistica
        private BigDecimal idPuc;
        private BigDecimal nrBurert;
        private Date dtBurert;
        private String cdRepertorio;
        private BigDecimal annoProtocollo;
        private BigDecimal cdProtocollo;
        private Date dtProtocollo;
        private boolean flInviatoAEnte;

        // MEV 40123
        private String classificaUrb;
        private BigDecimal annoFascicolo;
        private String idFascicoloUrb;
        private String oggettoFascicoloUrb;
        private String idSottofascicoloUrb;
        private String oggettoSottofascicoloUrb;

        // per mostrare i dati anagrafici in dettaglio SU in vista ufficio urbanistica
        private StrumentiUrbanisticiHelper.DatiAnagraficiDto datiAnagraficiDto;

        public SUDto() {
        }

        public String getFaseCollegata1() {
            return faseCollegata1;
        }

        public void setFaseCollegata1(String faseCollegata1) {
            this.faseCollegata1 = faseCollegata1;
        }

        public String getFaseCollegata2() {
            return faseCollegata2;
        }

        public void setFaseCollegata2(String faseCollegata2) {
            this.faseCollegata2 = faseCollegata2;
        }

        public Date getDtStato() {
            return dtStato;
        }

        public void setDtStato(Date dtStato) {
            this.dtStato = dtStato;
        }

        public String getDsDescrizione() {
            return dsDescrizione;
        }

        public void setDsDescrizione(String dsDescrizione) {
            this.dsDescrizione = dsDescrizione;
        }

        public String getCdKey() {
            return cdKey;
        }

        public void setCdKey(String cdKey) {
            this.cdKey = cdKey;
        }

        public Date getData() {
            return data;
        }

        public void setData(Date data) {
            this.data = data;
        }

        public long getIdStrumentiUrbanistici() {
            return idStrumentiUrbanistici;
        }

        public void setIdStrumentiUrbanistici(long idStrumentiUrbanistici) {
            this.idStrumentiUrbanistici = idStrumentiUrbanistici;
        }

        public BigDecimal getIdVers() {
            return idVers;
        }

        public void setIdVers(BigDecimal idVers) {
            this.idVers = idVers;
        }

        public String getTiStato() {
            return tiStato;
        }

        public void setTiStato(String tiStato) {
            this.tiStato = tiStato;
        }

        public Date getDtCreazione() {
            return dtCreazione;
        }

        public void setDtCreazione(Date dtCreazione) {
            this.dtCreazione = dtCreazione;
        }

        public BigDecimal getPriorita() {
            return priorita;
        }

        public void setPriorita(BigDecimal priorita) {
            this.priorita = priorita;
        }

        public long getIdUserIam() {
            return idUserIam;
        }

        public void setIdUserIam(long idUserIam) {
            this.idUserIam = idUserIam;
        }

        public BigDecimal getAnno() {
            return anno;
        }

        public void setAnno(BigDecimal anno) {
            this.anno = anno;
        }

        public String getNumero() {
            return numero;
        }

        public void setNumero(String numero) {
            this.numero = numero;
        }

        public String getNmAmbienteVers() {
            return nmAmbienteVers;
        }

        public void setNmAmbienteVers(String nmAmbienteVers) {
            this.nmAmbienteVers = nmAmbienteVers;
        }

        public String getNmTipoStrumentoUrbanistico() {
            return nmTipoStrumentoUrbanistico;
        }

        public void setNmTipoStrumentoUrbanistico(String nmTipoStrumentoUrbanistico) {
            this.nmTipoStrumentoUrbanistico = nmTipoStrumentoUrbanistico;
        }

        public String getTiFaseStrumento() {
            return tiFaseStrumento;
        }

        public void setTiFaseStrumento(String tiFaseStrumento) {
            this.tiFaseStrumento = tiFaseStrumento;
        }

        public String getOggetto() {
            return oggetto;
        }

        public void setOggetto(String oggetto) {
            this.oggetto = oggetto;
        }

        public BigDecimal getAnnoCollegato1() {
            return annoCollegato1;
        }

        public void setAnnoCollegato1(BigDecimal annoCollegato1) {
            this.annoCollegato1 = annoCollegato1;
        }

        public BigDecimal getAnnoCollegato2() {
            return annoCollegato2;
        }

        public void setAnnoCollegato2(BigDecimal annoCollegato2) {
            this.annoCollegato2 = annoCollegato2;
        }

        public String getIdentificativoCollegato1() {
            return identificativoCollegato1;
        }

        public void setIdentificativoCollegato1(String identificativoCollegato1) {
            this.identificativoCollegato1 = identificativoCollegato1;
        }

        public String getIdentificativoCollegato2() {
            return identificativoCollegato2;
        }

        public void setIdentificativoCollegato2(String identificativoCollegato2) {
            this.identificativoCollegato2 = identificativoCollegato2;
        }

        public String getCdErr() {
            return cdErr;
        }

        public void setCdErr(String cdErr) {
            this.cdErr = cdErr;
        }

        public String getDsErr() {
            return dsErr;
        }

        public void setDsErr(String dsErr) {
            this.dsErr = dsErr;
        }

        public PigStrumUrbAtto getTiAtto() {
            return tiAtto;
        }

        public void setTiAtto(PigStrumUrbAtto tiAtto) {
            this.tiAtto = tiAtto;
        }

        public BigDecimal getIdPuc() {
            return idPuc;
        }

        public void setIdPuc(BigDecimal idPuc) {
            this.idPuc = idPuc;
        }

        public BigDecimal getNrBurert() {
            return nrBurert;
        }

        public void setNrBurert(BigDecimal nrBurert) {
            this.nrBurert = nrBurert;
        }

        public Date getDtBurert() {
            return dtBurert;
        }

        public void setDtBurert(Date dtBurert) {
            this.dtBurert = dtBurert;
        }

        public String getCdRepertorio() {
            return cdRepertorio;
        }

        public void setCdRepertorio(String cdRepertorio) {
            this.cdRepertorio = cdRepertorio;
        }

        public BigDecimal getAnnoProtocollo() {
            return annoProtocollo;
        }

        public void setAnnoProtocollo(BigDecimal annoProtocollo) {
            this.annoProtocollo = annoProtocollo;
        }

        public BigDecimal getCdProtocollo() {
            return cdProtocollo;
        }

        public void setCdProtocollo(BigDecimal cdProtocollo) {
            this.cdProtocollo = cdProtocollo;
        }

        public Date getDtProtocollo() {
            return dtProtocollo;
        }

        public void setDtProtocollo(Date dtProtocollo) {
            this.dtProtocollo = dtProtocollo;
        }

        public boolean isFlInviatoAEnte() {
            return flInviatoAEnte;
        }

        public void setFlInviatoAEnte(boolean flInviatoAEnte) {
            this.flInviatoAEnte = flInviatoAEnte;
        }

        public StrumentiUrbanisticiHelper.DatiAnagraficiDto getDatiAnagraficiDto() {
            return datiAnagraficiDto;
        }

        public void setDatiAnagraficiDto(
                StrumentiUrbanisticiHelper.DatiAnagraficiDto datiAnagraficiDto) {
            this.datiAnagraficiDto = datiAnagraficiDto;
        }

        public String getClassificaUrb() {
            return classificaUrb;
        }

        public void setClassificaUrb(String classificaUrb) {
            this.classificaUrb = classificaUrb;
        }

        public BigDecimal getAnnoFascicolo() {
            return annoFascicolo;
        }

        public void setAnnoFascicolo(BigDecimal annoFascicolo) {
            this.annoFascicolo = annoFascicolo;
        }

        public String getIdFascicoloUrb() {
            return idFascicoloUrb;
        }

        public void setIdFascicoloUrb(String idFascicoloUrb) {
            this.idFascicoloUrb = idFascicoloUrb;
        }

        public String getOggettoFascicoloUrb() {
            return oggettoFascicoloUrb;
        }

        public void setOggettoFascicoloUrb(String oggettoFascicoloUrb) {
            this.oggettoFascicoloUrb = oggettoFascicoloUrb;
        }

        public String getIdSottofascicoloUrb() {
            return idSottofascicoloUrb;
        }

        public void setIdSottofascicoloUrb(String idSottofascicoloUrb) {
            this.idSottofascicoloUrb = idSottofascicoloUrb;
        }

        public String getOggettoSottofascicoloUrb() {
            return oggettoSottofascicoloUrb;
        }

        public void setOggettoSottofascicoloUrb(String oggettoSottofascicoloUrb) {
            this.oggettoSottofascicoloUrb = oggettoSottofascicoloUrb;
        }
    }

    public static class ListaSUDto {

        private long idStrumentiUrbanistici;
        private String nmTipoStrumentoUrbanistico;
        private String tiFaseStrumento;
        private long anno;
        private String cdKey;
        private String tiStato;
        private String dsDescrizione;
        private Date dtCreazione;
        private BigDecimal dimensione;

        public long getIdStrumentiUrbanistici() {
            return idStrumentiUrbanistici;
        }

        public void setIdStrumentiUrbanistici(long idStrumentiUrbanistici) {
            this.idStrumentiUrbanistici = idStrumentiUrbanistici;
        }

        public String getNmTipoStrumentoUrbanistico() {
            return nmTipoStrumentoUrbanistico;
        }

        public void setNmTipoStrumentoUrbanistico(String nmTipoStrumentoUrbanistico) {
            this.nmTipoStrumentoUrbanistico = nmTipoStrumentoUrbanistico;
        }

        public String getTiFaseStrumento() {
            return tiFaseStrumento;
        }

        public void setTiFaseStrumento(String tiFaseStrumento) {
            this.tiFaseStrumento = tiFaseStrumento;
        }

        public long getAnno() {
            return anno;
        }

        public void setAnno(long anno) {
            this.anno = anno;
        }

        public String getCdKey() {
            return cdKey;
        }

        public void setCdKey(String cdKey) {
            this.cdKey = cdKey;
        }

        public String getTiStato() {
            return tiStato;
        }

        public void setTiStato(String tiStato) {
            this.tiStato = tiStato;
        }

        public String getDsDescrizione() {
            return dsDescrizione;
        }

        public void setDsDescrizione(String dsDescrizione) {
            this.dsDescrizione = dsDescrizione;
        }

        public Date getDtCreazione() {
            return dtCreazione;
        }

        public void setDtCreazione(Date dtCreazione) {
            this.dtCreazione = dtCreazione;
        }

        public BigDecimal getDimensione() {
            return dimensione;
        }

        public void setDimensione(BigDecimal dimensione) {
            this.dimensione = dimensione;
        }
    }
}
