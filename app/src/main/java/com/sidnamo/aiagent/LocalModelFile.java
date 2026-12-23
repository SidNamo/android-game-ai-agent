package com.sidnamo.aiagent;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

final class LocalModelFile {
    static final long MAX=6L*1024*1024*1024,MIN=16L*1024*1024;
    private static final java.util.concurrent.atomic.AtomicBoolean IMPORTING=new java.util.concurrent.atomic.AtomicBoolean();
    static boolean importing(){return IMPORTING.get();}
    static File path(Context c){return new File(c.getFilesDir(),"semantic.litertlm");}
    static boolean available(Context c){File f=path(c);return f.isFile()&&f.length()>=MIN&&f.length()<=MAX;}
    static long importFile(Context c,Uri uri) throws IOException {
        if(!IMPORTING.compareAndSet(false,true))throw new IOException("Import already in progress");
        try{return copyFile(c,uri);}finally{IMPORTING.set(false);}
    }
    private static long copyFile(Context c,Uri uri) throws IOException {
        String name=null;
        try(var cursor=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()){
                name=cursor.getString(0);
                if(!cursor.isNull(1)){
                    long size=cursor.getLong(1);
                    if(size<MIN||size>MAX||size>c.getFilesDir().getUsableSpace()-64*1024*1024)
                        throw new IOException("Model size or free space");
                }
            }
        }
        if(name==null||!name.toLowerCase(java.util.Locale.ROOT).endsWith(".litertlm"))throw new IOException("Select a .litertlm model");
        File target=path(c),part=new File(c.getFilesDir(),"semantic-import.part");
        try{
            long total=0;
            try(var in=c.getContentResolver().openInputStream(uri);var out=new FileOutputStream(part)){
                if(in==null)throw new IOException("Cannot read model");
                byte[] buf=new byte[1024*1024];
                for(int n;(n=in.read(buf))!=-1;){
                    total+=n;if(total>MAX)throw new IOException("Model exceeds size limit");
                    out.write(buf,0,n);
                }
                out.getFD().sync();
            }
            if(total<MIN)throw new IOException("Incomplete model file");
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            return total;
        }finally{part.delete();}
    }
    private LocalModelFile(){}
}