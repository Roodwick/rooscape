package rt4;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draws item icons with the client's own code from a cache on disk: RooscapeItemIcons <cache dir> <out dir> [ids...] */
public final class RooscapeItemIcons {
	static File dir;

	static final class Disk extends Js5ResourceProvider {
		final int archive; final Cache cache, master;
		Disk(int archive) throws Exception {
			this.archive = archive;
			BufferedFile data = new BufferedFile(new FileOnDisk(new File(dir, "main_file_cache.dat2"), "r", -1L), 5200, 0);
			cache = new Cache(archive, data, new BufferedFile(new FileOnDisk(new File(dir, "main_file_cache.idx" + archive), "r", -1L), 6000, 0), 8000000);
			master = new Cache(255, data, new BufferedFile(new FileOnDisk(new File(dir, "main_file_cache.idx255"), "r", -1L), 6000, 0), 8000000);
		}
		public Js5Index fetchIndex() { byte[] raw = master.read(archive); return new Js5Index(raw, Buffer.crc32(raw, raw.length)); }
		public void prefetchGroup(int group) { }
		public int getPercentageComplete(int group) { return 100; }
		public byte[] fetchGroup(int group) { return cache.read(group); }
	}

	static Js5 js5(int archive) throws Exception { return new Js5(new Disk(archive), false, false); }

	public static void main(String[] a) throws Exception {
		dir = new File(a[0]);
		File out = new File(a[1]);
		Js5 models = js5(7), objs = js5(19), sprites = js5(8), tex = js5(9), mats = js5(26);
		Js5GlTextureProvider provider = new Js5GlTextureProvider(tex, mats, sprites, 20, false);
		TextureProvider flat = (TextureProvider) java.lang.reflect.Proxy.newProxyInstance(RooscapeItemIcons.class.getClassLoader(), new Class<?>[]{TextureProvider.class},
			(proxy, method, args) -> method.getName().equals("getAnimatedPixels") || method.getName().equals("getPixels") ? null : method.invoke(provider, args));
		Rasteriser.unpackTextures(provider);
		Rasteriser.setBrightness(0.7F);
		ObjTypeList.init(objs, null, models);
		boolean flatOnly = a.length > 2 && a[2].equals("--flat");  // average colours, as the exported sprites are
		int from = 0, to = ObjTypeList.capacity;
		java.util.List<Integer> ids = new java.util.ArrayList<>();
		for (int i = flatOnly ? 3 : 2; i < a.length; i++) ids.add(Integer.parseInt(a[i]));
		if (ids.isEmpty()) for (int i = from; i < to; i++) ids.add(i);
		int done = 0, textured = 0, failed = 0;
		StringBuilder list = new StringBuilder();
		for (int id : ids) {
			try {
				ObjType t = ObjTypeList.get(id);
				SoftwareModel m = t.getInvModel();
				if (m == null) continue;
				ObjTypeList.clearSprites();
				Rasteriser.textureProvider = flat;
				Sprite f = Inv.renderObjectSprite(3153952, false, id, false, 1, 1, false);
				Rasteriser.textureProvider = provider;
				Sprite s = Inv.renderObjectSprite(3153952, false, id, false, 1, 1, false);
				if (!(s instanceof SoftwareSprite) || !(f instanceof SoftwareSprite)) continue;
				SoftwareSprite sp = (SoftwareSprite) s;
				if (java.util.Arrays.equals(sp.pixels, ((SoftwareSprite) f).pixels)) { done++; continue; }
				textured++;
				BufferedImage img = new BufferedImage(sp.width, sp.height, BufferedImage.TYPE_INT_ARGB);
				for (int i = 0; i < sp.pixels.length; i++) {
					int p = sp.pixels[i];
					img.setRGB(i % sp.width, i / sp.width, p == 0 ? 0 : 0xff000000 | p);
				}
				ImageIO.write(img, "png", new File(out, id + ".png"));
			} catch (Throwable e) {
				failed++;
				if (failed < 10) System.err.println(id + ": " + e);
			}
		}
		System.out.println("looked at " + (done + textured) + " textured " + textured + " failed " + failed + " capacity " + ObjTypeList.capacity);
	}
}
