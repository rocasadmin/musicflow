package com.rocasadmin.musicflow.m01;
public final class QualityTest {
  static void check(boolean ok){if(!ok) throw new AssertionError();}
  public static void main(String[] args){
    check(Quality.openLicense("https://creativecommons.org/licenses/by-nc/4.0/"));
    check(Quality.openLicense("http://creativecommons.org/publicdomain/zero/1.0/"));
    check(!Quality.openLicense("https://creativecommons.org.evil.test/licenses/by/4.0/"));
    check(!Quality.openLicense("https://creativecommons.org/licenses/unknown/1.0/"));
    check(!Quality.openLicense(""));
    check(Quality.matches("Café música","Café - Música de autor"));
    check(!Quality.matches("dreams fleetwood mac","dreams other band"));
    check(!Quality.matches("cat","catalogue"));
    check(Quality.estimatedKbps(6000000,200)==240);
    check(Quality.estimatedKbps(6000000,0)==0);
    check(Quality.codec("m4a").contains("sin verificar"));
    check(Quality.losslessContainer("flac"));
    check(!Quality.losslessContainer("opus"));
    check(Quality.safeName("../foo:bar","mp3").equals("_foo_bar.mp3"));
    System.out.println("14 checks passed");
  }
}
