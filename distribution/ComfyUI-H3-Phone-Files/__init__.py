import asyncio
import ctypes
import hashlib
import io
import os
import shutil
import stat
import string
import sys
import winreg
from pathlib import Path, PureWindowsPath
from urllib.parse import urlsplit

from aiohttp import web
from PIL import Image, ImageOps, UnidentifiedImageError

import folder_paths
from server import PromptServer
from .motion_nodes import comfy_entrypoint


IMAGE_EXTENSIONS = {'.jpg', '.jpeg', '.png', '.webp', '.gif', '.bmp', '.tif', '.tiff', '.avif'}
MEDIA_EXTENSIONS = {
    'image': IMAGE_EXTENSIONS,
    'video': {'.mp4', '.mov', '.mkv', '.webm', '.avi', '.m4v', '.ts', '.mts'},
    'audio': {'.wav', '.mp3', '.flac', '.ogg', '.oga', '.opus', '.m4a', '.aac', '.webm'},
}
PAGE_SIZE = 80
routes = PromptServer.instance.routes
PHONE_DIRECTORY = Path(__file__).parent / 'phone'
PHONE_ASSETS = {'index.html', 'style.css', 'app.mjs', 'computer-files.mjs', 'workflows.json'}


@routes.get('/h3-phone')
async def phone_redirect(request):
    raise web.HTTPFound('/h3-phone/')


@routes.get('/h3-phone/')
async def phone_index(request):
    return web.FileResponse(PHONE_DIRECTORY / 'index.html', headers={'Cache-Control': 'no-cache'})


@routes.get('/h3-phone/{asset}')
async def phone_asset(request):
    name = request.match_info['asset']
    if name not in PHONE_ASSETS:
        raise web.HTTPNotFound()
    return web.FileResponse(PHONE_DIRECTORY / name, headers={'Cache-Control': 'no-cache'})


@routes.get('/extensions/ComfyUI-ximiao-H3-Toolbox-main/phone/')
@routes.get('/extensions/ComfyUI-ximiao-H3-Toolbox-main/phone/{asset}')
@routes.get('/extensions/ComfyUI-ximiao-H3-Toolbox/phone/')
@routes.get('/extensions/ComfyUI-ximiao-H3-Toolbox/phone/{asset}')
async def old_phone_address(request):
    name = request.match_info.get('asset', 'index.html')
    if name not in PHONE_ASSETS:
        raise web.HTTPNotFound()
    destination = '/h3-phone/' if name == 'index.html' else '/h3-phone/' + name
    if request.query_string:
        destination += '?' + request.query_string
    raise web.HTTPFound(destination)


def drives():
    return [Path(f'{letter}:/') for letter in string.ascii_uppercase
            if ctypes.windll.kernel32.GetDriveTypeW(f'{letter}:\\') in (2, 3)]


def media_kind(value):
    if value not in MEDIA_EXTENSIONS:
        raise web.HTTPBadRequest(text='素材类型只能是 image、video 或 audio')
    return value


def local_path(value, kind=None):
    path = Path(value)
    if not path.is_absolute() or str(path).startswith('\\\\'):
        raise web.HTTPBadRequest(text='请输入电脑上的完整路径，例如 D:\\照片')
    try:
        path = path.resolve(strict=True)
    except FileNotFoundError:
        raise web.HTTPNotFound(text='文件或文件夹不存在')
    if not any(path.is_relative_to(root) for root in drives()):
        raise web.HTTPForbidden(text='只能浏览本机磁盘')
    if kind and (not path.is_file() or path.suffix.lower() not in MEDIA_EXTENSIONS[kind]):
        raise web.HTTPBadRequest(text='文件类型与所选素材类型不符')
    return path


def same_origin(request):
    origin = request.headers.get('Origin') or request.headers.get('Referer')
    if request.headers.get('Sec-Fetch-Site') == 'cross-site':
        raise web.HTTPForbidden(text='请从手机工作台打开电脑文件')
    if origin and urlsplit(origin).netloc.lower() != request.host.lower():
        raise web.HTTPForbidden(text='请从手机工作台打开电脑文件')
    if request.method == 'POST' and not origin:
        raise web.HTTPForbidden(text='缺少来源信息，请刷新手机工作台')


@web.middleware
async def file_errors(request, handler):
    try:
        same_origin(request)
        return await handler(request)
    except web.HTTPException as exc:
        return web.json_response({'error': exc.text}, status=exc.status)
    except PermissionError:
        return web.json_response({'error': '这个文件夹没有读取权限，请选择其他目录'}, status=403)
    except (OSError, ValueError) as exc:
        return web.json_response({'error': str(exc)}, status=400)


def endpoint(handler):
    async def wrapped(request):
        return await file_errors(request, handler)
    return wrapped


def shortcuts():
    result = []
    shell_folders = r'Software\Microsoft\Windows\CurrentVersion\Explorer\User Shell Folders'
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, shell_folders) as key:
        for name, label in [('Desktop', '桌面'), ('My Pictures', '图片'),
                            ('{374DE290-123F-4565-9164-39C4925E467B}', '下载')]:
            try:
                path = Path(os.path.expandvars(winreg.QueryValueEx(key, name)[0]))
            except FileNotFoundError:
                continue
            if path.is_dir():
                result.append({'name': label, 'path': str(path)})
    result.extend({'name': f'{path.drive} 磁盘', 'path': str(path)} for path in drives())
    return result


@routes.get('/h3-phone/files/roots')
@endpoint
async def roots(request):
    return web.json_response({'locations': await asyncio.to_thread(shortcuts)})


@routes.get('/h3-phone/files/capabilities')
@endpoint
async def capabilities(request):
    return web.json_response({'kinds': list(MEDIA_EXTENSIONS),
                              'output_delete': True, 'output_exists': True, 'toolbox_bridge': 1})


def list_directory(path, query, offset, kind):
    folders, media = [], []
    with os.scandir(path) as entries:
        for entry in entries:
            if entry.name.startswith(('.', '$')) or query not in entry.name.casefold():
                continue
            try:
                stat = entry.stat()
                if stat.st_file_attributes & 6:
                    continue
                if entry.is_dir():
                    folders.append({'name': entry.name, 'path': entry.path, 'kind': 'folder'})
                elif entry.is_file() and Path(entry.name).suffix.lower() in MEDIA_EXTENSIONS[kind]:
                    media.append({'name': entry.name, 'path': entry.path, 'kind': kind,
                                   'size': stat.st_size, 'modified': stat.st_mtime_ns})
            except (PermissionError, FileNotFoundError):
                continue
    folders.sort(key=lambda item: item['name'].casefold())
    media.sort(key=lambda item: (-item['modified'], item['name'].casefold()))
    items = folders + media
    return {'path': str(path), 'parent': str(path.parent) if path.parent != path else '',
            'items': items[offset:offset + PAGE_SIZE], 'total': len(items),
            'next_offset': offset + PAGE_SIZE if offset + PAGE_SIZE < len(items) else None}


@routes.get('/h3-phone/files/list')
@endpoint
async def listing(request):
    path = local_path(request.query.get('path', ''))
    if not path.is_dir():
        raise web.HTTPBadRequest(text='请输入文件夹路径')
    offset = max(0, int(request.query.get('offset', 0)))
    kind = media_kind(request.query.get('kind', 'image'))
    result = await asyncio.to_thread(list_directory, path, request.query.get('q', '').casefold(), offset, kind)
    return web.json_response(result, headers={'Cache-Control': 'no-store'})


def thumbnail(path):
    with Image.open(path) as source:
        source.draft('RGB', (480, 480))
        image = ImageOps.exif_transpose(source)
        image.thumbnail((480, 480))
        buffer = io.BytesIO()
        image.convert('RGB').save(buffer, format='JPEG', quality=82)
        return buffer.getvalue()


@routes.get('/h3-phone/files/thumbnail')
@endpoint
async def preview(request):
    path = local_path(request.query.get('path', ''), kind='image')
    try:
        data = await asyncio.to_thread(thumbnail, path)
    except UnidentifiedImageError:
        raise web.HTTPUnprocessableEntity(text='无法预览此图片格式')
    return web.Response(body=data, content_type='image/jpeg', headers={'Cache-Control': 'private, max-age=300'})


def import_media(paths, kind, project):
    sources = [local_path(value, kind=kind) for value in paths]
    if kind == 'video':
        return import_videos(sources, project)
    subfolder = 'h3-phone/computer' if kind == 'image' else 'h3-phone/computer-audio'
    destination = Path(folder_paths.get_input_directory()) / subfolder
    destination.mkdir(parents=True, exist_ok=True)
    added = []
    for source in sources:
        stat = source.stat()
        fingerprint = f'{source}|{stat.st_size}|{stat.st_mtime_ns}'
        name = hashlib.sha256(fingerprint.encode()).hexdigest()[:20] + source.suffix.lower()
        target = destination / name
        if not target.exists():
            shutil.copyfile(source, target)
        added.append({'filename': name, 'subfolder': subfolder, 'type': 'input',
                      'name': source.stem, 'label': source.stem})
    return added


def import_videos(sources, project):
    modules = [module for name, module in list(sys.modules.items())
               if name.endswith('.long_video.comfyui.uploaded_video_store')]
    if len(modules) != 1:
        raise ValueError('H3 Toolbox 视频库未加载，请启用插件后重启 ComfyUI')
    uploads = modules[0]
    uploads.create_upload_project(project)
    added = []
    for source in sources:
        if source.stat().st_size > uploads.MAX_UPLOAD_BYTES:
            raise ValueError('视频超过 2 GB，请先裁短后导入')
        _, partial = uploads.open_partial(project)
        try:
            shutil.copyfile(source, partial)
            record = uploads.import_upload(project, partial, source.name)
        finally:
            Path(partial).unlink(missing_ok=True)
        added.append(next(video for video in uploads.list_uploads(project)['videos']
                          if video['storage_name'] == record['storage_name']))
        PromptServer.instance.send_sync('amiaomiao_h3/lvm/uploads_changed',
                                       {'scope': 'uploads', 'project': project,
                                        'segment_id': record['segment_id'], 'action': 'import'})
    return added


@routes.post('/h3-phone/files/import')
@endpoint
async def import_files(request):
    body = await request.json()
    paths = body.get('paths')
    if not isinstance(paths, list) or not paths or not all(isinstance(path, str) for path in paths):
        raise web.HTTPBadRequest(text='请先选择素材')
    kind = media_kind(body.get('kind', 'image'))
    project = body.get('project', '')
    if kind == 'video' and (not isinstance(project, str) or not project.strip()):
        raise web.HTTPBadRequest(text='请先选择视频素材库')
    items = await asyncio.to_thread(import_media, paths, kind, project)
    return web.json_response({{'image': 'images', 'audio': 'audios', 'video': 'videos'}[kind]: items})


def output_file_path(filename, subfolder, file_type):
    if not all(isinstance(value, str) for value in (filename, subfolder, file_type)):
        raise web.HTTPBadRequest(text='filename、subfolder、type 必须是字符串')
    if file_type not in ('output', 'temp'):
        raise web.HTTPBadRequest(text='只支持 output 或 temp 中的作品')
    if not filename or '/' in filename or '\\' in filename:
        raise web.HTTPBadRequest(text='filename 必须是单个文件名')
    subfolder = subfolder.replace('\\', '/')
    if subfolder.startswith('/'):
        raise web.HTTPBadRequest(text='subfolder 必须是相对目录')
    parts = [part for part in subfolder.split('/') if part] + [filename]
    if any(part in ('.', '..') or part.endswith((' ', '.'))
           or PureWindowsPath(part).is_reserved()
           or any(ord(char) < 32 or char in '<>:"|?*' for char in part)
           for part in parts):
        raise web.HTTPBadRequest(text='文件路径不能包含路径穿越、设备名或非法字符')
    extensions = set().union(*MEDIA_EXTENSIONS.values())
    if Path(filename).suffix.lower() not in extensions:
        raise web.HTTPBadRequest(text='只支持图片、视频或音频文件')
    root = Path(folder_paths.get_output_directory() if file_type == 'output'
                else folder_paths.get_temp_directory()).resolve()
    path = root.joinpath(*parts).resolve()
    if not path.is_relative_to(root):
        raise web.HTTPForbidden(text='文件路径超出对应的 ComfyUI 目录')
    if path == root or path.suffix.lower() not in extensions:
        raise web.HTTPBadRequest(text='目标必须是支持的单个媒体文件')
    return path


def output_files_exist(files):
    exists = []
    for index, item in enumerate(files):
        if not isinstance(item, dict):
            raise web.HTTPBadRequest(text=f'files[{index}] 必须是 JSON 对象')
        try:
            path = output_file_path(item.get('filename'), item.get('subfolder'), item.get('type'))
            try:
                mode = path.stat().st_mode
            except FileNotFoundError:
                exists.append(False)
                continue
            if not stat.S_ISREG(mode):
                raise web.HTTPBadRequest(text='目标不是普通媒体文件，不能是目录或特殊文件')
        except web.HTTPException as exc:
            raise type(exc)(text=f'files[{index}]：{exc.text}') from exc
        except PermissionError:
            raise web.HTTPForbidden(text=f'files[{index}]：没有权限读取作品或所在目录')
        except (OSError, ValueError, RuntimeError) as exc:
            raise web.HTTPBadRequest(text=f'files[{index}]：无法检查作品：{exc}')
        exists.append(True)
    return exists


@routes.post('/h3-phone/output/exists')
@endpoint
async def output_exists(request):
    try:
        body = await request.json()
    except ValueError:
        raise web.HTTPBadRequest(text='请求体必须是有效的 JSON')
    if not isinstance(body, dict) or not isinstance(body.get('files'), list):
        raise web.HTTPBadRequest(text='请求体必须是包含 files 数组的 JSON 对象')
    files = body['files']
    if len(files) > 1000:
        raise web.HTTPBadRequest(text='files 数组最多包含 1000 项')
    exists = await asyncio.to_thread(output_files_exist, files)
    return web.json_response({'exists': exists}, headers={'Cache-Control': 'no-store'})


def delete_output_file(filename, subfolder, file_type):
    queue = PromptServer.instance.prompt_queue
    with queue.mutex:
        # 与入队、取任务共用锁，检查后直到删除完成都不能启动新任务。
        if queue.currently_running or queue.queue:
            raise web.HTTPConflict(text='有正在执行或等待的任务，请等队列空闲后再删除作品')
        path = output_file_path(filename, subfolder, file_type)
        deleted = False
        try:
            if not stat.S_ISREG(path.stat().st_mode):
                raise web.HTTPBadRequest(text='只能删除单个媒体文件，不能删除目录或特殊文件')
            path.unlink()
            deleted = True
        except FileNotFoundError:
            pass

        def matches(record):
            if not isinstance(record, dict) or record.get('type', 'output') != file_type:
                return False
            try:
                return output_file_path(record.get('filename'), record.get('subfolder', ''),
                                        file_type) == path
            except (web.HTTPException, OSError, ValueError, RuntimeError):
                return False

        for job in queue.history.values():
            outputs = job.get('outputs', {})
            for node_id, output in outputs.items():
                if not isinstance(output, dict):
                    continue
                updated = dict(output)
                for key in ('images', 'videos', 'gifs', 'audio', 'h3v3_film'):
                    records = output.get(key)
                    if isinstance(records, list):
                        updated[key] = [record for record in records if not matches(record)]
                # 不原地改列表或节点字典，避免改到执行缓存共享的 UI 数据。
                outputs[node_id] = updated
    return deleted


@routes.post('/h3-phone/output/delete')
@endpoint
async def delete_output(request):
    try:
        body = await request.json()
    except ValueError:
        raise web.HTTPBadRequest(text='请求体必须是有效的 JSON')
    if not isinstance(body, dict):
        raise web.HTTPBadRequest(text='请求体必须是 JSON 对象')
    filename, subfolder, file_type = (body.get(key) for key in ('filename', 'subfolder', 'type'))
    try:
        deleted = await asyncio.to_thread(delete_output_file, filename, subfolder, file_type)
    except PermissionError:
        raise web.HTTPForbidden(text='无法删除作品，请检查文件权限或文件是否被占用')
    except (OSError, ValueError, RuntimeError) as exc:
        raise web.HTTPBadRequest(text=f'无法删除作品：{exc}')
    item = {'filename': filename, 'subfolder': subfolder, 'type': file_type}
    PromptServer.instance.send_sync('h3-phone/outputs_changed', item)
    return web.json_response({'ok': True, 'deleted': deleted, **item})


from .toolbox_bridge import register_toolbox_routes
from .motion_stages import route_motion_stage

register_toolbox_routes(routes, endpoint)
PromptServer.instance.add_on_prompt_handler(route_motion_stage)
