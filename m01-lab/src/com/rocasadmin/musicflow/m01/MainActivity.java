package com.rocasadmin.musicflow.m01;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int INK=Color.rgb(19,34,48), MUTED=Color.rgb(92,107,121),
        BG=Color.rgb(244,247,249), TEAL=Color.rgb(0,116,113), LINE=Color.rgb(216,226,231), WHITE=Color.WHITE;
    private EditText query;private Button search, cancelSearch;
    private LinearLayout root, results, sourceStats, catalog;
    private TextView summary;
    private Spinner filter;
    private final List<Sources.Candidate> all=new ArrayList<>();
    private final Map<String,String> states=new LinkedHashMap<>();
    private final List<Future<?>> tasks=new ArrayList<>();
    private final ExecutorService pool=Executors.newFixedThreadPool(4), downloads=Executors.newSingleThreadExecutor();
    private int generation=0,pending=0;
    private Future<?> downloadTask;
    private String lastQuery="";
    private boolean downloading;
    private interface Finder {List<Sources.Candidate> run() throws Exception;}
    private interface Transfer {Acquisition.Result run(Acquisition.Progress progress)throws Exception;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());
                v.setPadding(in.left,in.top,in.right,in.bottom);
            } else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout content=vertical();content.setPadding(dp(18),dp(20),dp(18),dp(26));scroll.addView(content);
        LinearLayout header=horizontal();header.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand=label("MusicFlow",26,INK,true);header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button cfg=button("Configurar",false);cfg.setOnClickListener(v->settings());header.addView(cfg);content.addView(header);
        TextView eyebrow=label("M01  /  ADQUISICIÓN",12,TEAL,true);spaced(content,eyebrow,3);
        spaced(content,label("Encuentra tu música",30,INK,true),14);
        spaced(content,label("Busca una canción y compara los archivos disponibles antes de descargar. Se conserva el original, sin conversión.",15,MUTED,false),6);
        query=new EditText(this);query.setSingleLine(true);query.setTextColor(INK);query.setHintTextColor(MUTED);query.setTextSize(17);query.setHint("Título y artista (opcional)");
        query.setPadding(dp(14),dp(13),dp(14),dp(13));query.setBackground(shape(WHITE,LINE,12));
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);query.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        query.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEARCH){startSearch();return true;}return false;});
        spaced(content,query,14);
        LinearLayout actions=horizontal();
        search=button("Buscar música",true);search.setOnClickListener(v->startSearch());actions.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));
        cancelSearch=button("Cancelar",false);cancelSearch.setEnabled(false);cancelSearch.setOnClickListener(v->stopSearch());
        LinearLayout.LayoutParams sc=new LinearLayout.LayoutParams(-2,dp(48));sc.leftMargin=dp(8);actions.addView(cancelSearch,sc);spaced(content,actions,9);
        Button local=button("Importar un archivo de audio",false);local.setOnClickListener(v->openFilePicker());spaced(content,local,8);
        sourceStats=vertical();spaced(content,sourceStats,16);
        summary=label("Escribe el título para comenzar.",16,INK,true);spaced(content,summary,14);
        filter=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"Descargables primero","Todos los resultados","Internet Archive","Wikimedia Commons","Jamendo","Audius"});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);filter.setAdapter(adapter);
        filter.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){render();}
            public void onNothingSelected(AdapterView<?> p){}
        });
        spaced(content,filter,6);
        results=vertical();spaced(content,results,6);
        catalog=vertical();spaced(content,catalog,16);
        setContentView(root);
        states.put("Internet Archive","Sin cuenta · archivos con licencia abierta");
        states.put("Wikimedia Commons","Sin cuenta · archivos con licencia abierta");
        states.put("Jamendo",jamendoKey().isEmpty()?"Client ID opcional en Configurar":"Client ID configurado");
        states.put("Audius","Sin cuenta · catálogo y descargas habilitadas");
        states.put("Spotify","Sin integración de catálogo · descarga directa no disponible");
        renderStatuses();
    }
    private int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+0.5f);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private GradientDrawable shape(int bg,int border,int radius){GradientDrawable d=new GradientDrawable();d.setColor(bg);d.setCornerRadius(dp(radius));d.setStroke(dp(1),border);return d;}
    private TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setLineSpacing(dp(2),1f);return t;
    }
    private Button button(String s,boolean primary){
        Button b=new Button(this);b.setText(s);b.setTextSize(14);b.setAllCaps(false);
        b.setTextColor(primary?WHITE:TEAL);b.setBackground(shape(primary?TEAL:WHITE,primary?TEAL:LINE,10));
        b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setMinHeight(dp(44));b.setMinimumHeight(dp(44));return b;
    }
    private void spaced(LinearLayout parent,View child,int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(child,p);
    }
    private String jamendoKey(){return getPreferences(MODE_PRIVATE).getString("jamendo_id","");}
    private void settings(){
        LinearLayout form=vertical();form.setPadding(dp(20),dp(10),dp(20),dp(8));
        form.addView(label("Jamendo permite buscar música con un Client ID propio de su portal de desarrolladores. No se necesita contraseña.",14,MUTED,false));
        EditText key=new EditText(this);key.setSingleLine(true);key.setText(jamendoKey());key.setHint("Client ID (opcional)");spaced(form,key,6);
        Button link=button("Abrir portal de Jamendo",false);link.setOnClickListener(v->openPage("https://developer.jamendo.com/"));spaced(form,link,8);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("Fuentes y cuenta opcional").setView(form)
            .setNegativeButton("Cerrar",null).setPositiveButton("Guardar",null).create();
        dlg.setOnShowListener(d->dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String id=key.getText().toString().trim();
            if(!id.isEmpty()&&!id.matches("[A-Za-z0-9_-]{3,100}")){key.setError("Client ID no válido");return;}
            getPreferences(MODE_PRIVATE).edit().putString("jamendo_id",id).apply();
            states.put("Jamendo",id.isEmpty()?"Client ID opcional en Configurar":"Client ID guardado · vuelve a buscar");
            renderStatuses();dlg.dismiss();
        }));
        dlg.show();
    }
    private void startSearch(){
        String q=query.getText().toString().trim();
        if(q.length()<2||q.length()>120){query.setError("Escribe entre 2 y 120 caracteres");return;}
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);query.clearFocus();
        stopTasks();generation++;pending=0;lastQuery=q;all.clear();
        states.clear();
        final int gen=generation;
        launch(gen,"Internet Archive",()->Sources.archive(q));
        launch(gen,"Wikimedia Commons",()->Sources.commons(q));
        String client=jamendoKey();
        if(client.isEmpty())states.put("Jamendo","No configurado · Client ID gratuito opcional");
        else launch(gen,"Jamendo",()->Sources.jamendo(q,client));
        launch(gen,"Audius",()->Sources.audius(q));
        states.put("Spotify","Sin integración de catálogo · descarga directa no disponible");
        cancelSearch.setEnabled(true);
        filter.setSelection(0);
        renderStatuses();render();renderCatalog(q);
    }
    private void launch(int gen,String source,Finder finder){
        pending++;states.put(source,"Buscando…");
        tasks.add(pool.submit(()->{
            List<Sources.Candidate> found=null;String error=null;
            try{found=finder.run();}catch(Exception e){error=safeError(e);}
            final List<Sources.Candidate> f=found;final String err=error;
            runOnUiThread(()->{
                if(isDestroyed()||generation!=gen)return;
                if(f!=null){all.addAll(f);states.put(source,f.size()+" opciones");}else states.put(source,"No disponible · "+err);
                pending--;if(pending==0)cancelSearch.setEnabled(false);
                renderStatuses();render();
            });
        }));
    }
    private static String safeError(Exception e){
        // No URLs, keys or other credentials are shown in exception output.
        String msg=e.getMessage();
        if(e instanceof java.net.SocketTimeoutException)return "Tiempo de espera agotado";
        if(e instanceof java.net.UnknownHostException)return "Sin conexión a esta fuente";
        if(e instanceof java.io.InterruptedIOException)return "Interrumpido";
        if(msg!=null&&msg.matches("HTTP [0-9]{3}"))return msg;
        if(msg!=null&&!msg.contains("http")&&!msg.contains("client_id")&&!msg.contains("\n")&&msg.length()<140
            && (e instanceof java.io.IOException))return msg;
        return "No se pudo completar ("+e.getClass().getSimpleName()+")";
    }
    private void stopTasks(){for(Future<?> f:tasks)f.cancel(true);tasks.clear();}
    private void stopSearch(){generation++;stopTasks();pending=0;for(String key:new ArrayList<>(states.keySet()))if(states.get(key).equals("Buscando…"))states.put(key,"Búsqueda cancelada");cancelSearch.setEnabled(false);renderStatuses();render();}
    private void renderStatuses(){
        sourceStats.removeAllViews();
        for(Map.Entry<String,String> e:states.entrySet()){
            LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(9),dp(6),dp(9),dp(6));
            row.addView(label(e.getKey(),13,INK,true),new LinearLayout.LayoutParams(dp(126),-2));
            row.addView(label(e.getValue(),12,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
            sourceStats.addView(row);
        }
    }
    private void render(){
        if(results==null||summary==null)return;
        results.removeAllViews();Set<String> seen=new HashSet<>();
        List<Sources.Candidate> shown=new ArrayList<>();int available=0;
        for(Sources.Candidate c:all){
            if(!seen.add(c.source+"|"+c.sourceId+"|"+c.ext))continue;
            if(c.downloadable())available++;
            int f=filter.getSelectedItemPosition();
            if(f==2&&!c.source.equals("Internet Archive")||f==3&&!c.source.equals("Wikimedia Commons")||f==4&&!c.source.equals("Jamendo")||f==5&&!c.source.equals("Audius"))continue;
            shown.add(c);
        }
        if(filter.getSelectedItemPosition()==0)shown.sort((a,b)->{
            if(a.downloadable()!=b.downloadable())return a.downloadable()?-1:1;
            return Boolean.compare(Quality.losslessContainer(b.ext),Quality.losslessContainer(a.ext));
        });
        if(lastQuery.isEmpty())summary.setText("Escribe el título para comenzar.");
        else summary.setText(available+" descargables · "+(seen.size()-available)+" de catálogo"+(pending>0?" · buscando…":""));
        if(!lastQuery.isEmpty()&&shown.isEmpty()&&pending==0)
            results.addView(label("Sin resultados en este filtro. Prueba sólo el título o consulta los catálogos externos. No todas las canciones tienen archivos gratuitos autorizados.",14,MUTED,false));
        for(Sources.Candidate c:shown)spaced(results,card(c),10);
    }
    private View card(Sources.Candidate c){
        LinearLayout box=vertical();box.setBackground(shape(WHITE,LINE,14));box.setPadding(dp(14),dp(13),dp(14),dp(13));
        LinearLayout top=horizontal();
        top.addView(label(c.source,12,TEAL,true),new LinearLayout.LayoutParams(0,-2,1));
        top.addView(label(c.downloadable()?"DESCARGA DISPONIBLE":"SOLO CATÁLOGO",11,c.downloadable()?TEAL:MUTED,true));box.addView(top);
        spaced(box,label(c.title,19,INK,true),7);
        if(!c.artist.isEmpty())spaced(box,label(c.artist,14,MUTED,false),2);
        spaced(box,label(c.label(),14,INK,true),9);
        String dur=c.duration>0?String.format(Locale.US,"%d:%02d",(long)c.duration/60,(long)c.duration%60)+" · ":"";
        spaced(box,label(dur+Quality.formatSize(c.bytes),13,MUTED,false),4);
        spaced(box,label(c.license,12,MUTED,false),5);
        LinearLayout buttons=horizontal();
        Button view=button("Ver fuente",false);view.setOnClickListener(v->openPage(c.page));
        buttons.addView(view,new LinearLayout.LayoutParams(0,dp(45),1));
        if(c.downloadable()){
            Button down=button("Elegir y descargar",true);down.setOnClickListener(v->confirm(c));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(45),1);lp.leftMargin=dp(7);buttons.addView(down,lp);
        }
        spaced(box,buttons,11);return box;
    }
    private void renderCatalog(String q){
        catalog.removeAllViews();
        spaced(catalog,label("Otros catálogos",18,INK,true),10);
        spaced(catalog,label("Abren las plataformas oficiales fuera de M01. Spotify no ofrece aquí resultados, archivos ni calidad verificable; la descarga directa no está disponible.",13,MUTED,false),5);
        String[][] sites={{"YouTube Music","https://music.youtube.com/search?q="+Sources.enc(q)},
            {"Spotify","https://open.spotify.com/search/"+Sources.enc(q)},
            {"Deezer","https://www.deezer.com/search/"+Sources.enc(q)},
            {"SoundCloud","https://soundcloud.com/search/sounds?q="+Sources.enc(q)},
            {"Bandcamp","https://bandcamp.com/search?q="+Sources.enc(q)},
            {"Qobuz","https://www.qobuz.com/search?q="+Sources.enc(q)},
            {"TIDAL","https://tidal.com/search?q="+Sources.enc(q)}};
        for(String[] s:sites){
            Button b=button(s[0]+" · abrir búsqueda",false);b.setOnClickListener(v->openPage(s[1]));spaced(catalog,b,6);
        }
    }
    private void confirm(Sources.Candidate c){
        new AlertDialog.Builder(this).setTitle("Descargar archivo original")
          .setMessage(c.title+"\n"+c.source+" · "+c.label()+"\n\nVerifica la grabación y condiciones de licencia en la fuente. No se comprime ni convierte. Se guardará el archivo y su manifiesto en Descargas/MusicFlow M01.")
          .setNegativeButton("Cancelar",null).setPositiveButton("Descargar",(d,w)->transfer(c.title,p->Acquisition.download(getApplicationContext(),c,p))).show();
    }
    private void openPage(String url){
        if(Sources.safeHttps(url).isEmpty()){Toast.makeText(this,"Fuente no disponible",Toast.LENGTH_SHORT).show();return;}
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(ActivityNotFoundException e){Toast.makeText(this,"Instala un navegador",Toast.LENGTH_LONG).show();}
    }
    private void openFilePicker(){
        if(downloading){Toast.makeText(this,"Hay una adquisición en curso",Toast.LENGTH_SHORT).show();return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,100);
    }
    @Override protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);
        if(req==100&&code==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();
            transfer(Acquisition.localName(this,uri),p->Acquisition.importFile(getApplicationContext(),uri,p));
        }
    }
    private void transfer(String title,Transfer fn){
        if(downloading){Toast.makeText(this,"Ya hay una adquisición en curso",Toast.LENGTH_SHORT).show();return;}
        downloading=true;
        LinearLayout panel=vertical();panel.setPadding(dp(20),dp(14),dp(20),dp(14));
        TextView state=label("Conectando…",15,MUTED,false);panel.addView(state);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);spaced(panel,bar,12);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(title).setView(panel).setCancelable(false).setNegativeButton("Cancelar",null).create();
        dlg.setOnShowListener(d->dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{
            if(downloadTask!=null)downloadTask.cancel(true);
            state.setText("Cancelando…");dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            // If cancelled before it starts, no worker will publish; permit a new attempt.
            downloading=false;dlg.dismiss();
        }));
        dlg.show();
        downloadTask=downloads.submit(()->{
            try{
                Acquisition.Result result=fn.run((bytes,total)->runOnUiThread(()->{
                    if(!dlg.isShowing())return;
                    state.setText(Quality.formatSize(bytes)+(total>0?" / "+Quality.formatSize(total):""));
                    if(total>0){bar.setIndeterminate(false);bar.setMax(100);bar.setProgress((int)Math.min(100,bytes*100.0/total));}
                }));
                runOnUiThread(()->{
                    if(isDestroyed()||!dlg.isShowing())return;
                    downloading=false;dlg.dismiss();
                    String quality=result.codec+"\n"+(result.sampleRate>0?result.sampleRate+" Hz":"Frecuencia no informada")+" · "+result.channels+" canales\n"+Quality.formatSize(result.bytes);
                    new AlertDialog.Builder(this).setTitle("Archivo guardado")
                        .setMessage(result.name+"\n\n"+quality+"\nSHA-256: "+result.hash+"\n\nLectura de pista comprobada. No se certificó decodificación completa.\nDescargas/MusicFlow M01")
                        .setPositiveButton("Aceptar",null)
                        .setNeutralButton("Abrir audio",(d,w)->{
                            Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(result.uri,"audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            try{startActivity(i);}catch(Exception e){Toast.makeText(this,"Abre el archivo desde Descargas",Toast.LENGTH_LONG).show();}
                        }).show();
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(isDestroyed()||!dlg.isShowing())return;
                    downloading=false;dlg.dismiss();
                    new AlertDialog.Builder(this).setTitle("No se pudo adquirir el audio").setMessage(safeError(e)).setPositiveButton("Cerrar",null).show();
                });
            }
        });
    }
    @Override protected void onDestroy(){generation++;stopTasks();pool.shutdownNow();downloads.shutdownNow();super.onDestroy();}
}
